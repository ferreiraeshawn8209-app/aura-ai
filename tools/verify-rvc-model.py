#!/usr/bin/env python
"""Verify an RVC checkpoint loads through the local converter's own code on CPU.

What it proves:
  1. The converter's real loader accepts the file on CPU:
     ``RVCInference(device="cpu:0").load_model(path)`` -- the same call
     ``tools/rvc-server/rvc-server/server.py`` makes on ``POST /convert``.
  2. The reported model is v2, 40 kHz and pitch-enabled (``f0=1``).
  3. The weights are not a silent mismatch: they load into
     ``SynthesizerTrnMs768NSFsid`` with ``strict=True`` (every tensor name and
     shape must match). The converter itself loads with ``strict=False`` and a
     hardcoded version, so it would accept a wrong file without complaint.

It performs no conversion and no inference.

Usage (any Python works; the script re-execs into the converter's venv):
  python tools/verify-rvc-model.py [path/to/model.pth]

Exit codes: 0 = valid v2/40k/f0=1 checkpoint, 1 = anything else.
"""
from __future__ import annotations

import os
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
CONVERTER_DIR = REPO_ROOT / "tools" / "rvc-server" / "rvc-server"
VENV_PYTHON = CONVERTER_DIR / ".venv310" / "Scripts" / "python.exe"
VENV_SITE = CONVERTER_DIR / ".venv310" / "Lib" / "site-packages"
DEFAULT_MODEL = CONVERTER_DIR / "models" / "vocsun_81734cbe_TEST_1_EPOCH.pth"
REEXEC_FLAG = "AURA_RVC_VERIFY_REEXEC"


def fail(message: str) -> "NoReturn":
    print(f"FAIL: {message}", file=sys.stderr)
    sys.exit(1)


def ensure_converter_python() -> None:
    """Re-exec into the converter venv if its packages are not importable here."""
    try:
        import torch  # noqa: F401
        import rvc_python  # noqa: F401
        return
    except Exception:
        pass
    if os.environ.get(REEXEC_FLAG) == "1":
        fail(
            "the converter's packages are not importable even with "
            f"{VENV_PYTHON} (rerun with that interpreter and the full error)"
        )
    if not VENV_PYTHON.is_file():
        fail(f"converter interpreter not found at {VENV_PYTHON}")
    if not VENV_SITE.is_dir():
        fail(f"converter site-packages not found at {VENV_SITE}")
    env = dict(os.environ, **{REEXEC_FLAG: "1"})
    sys.exit(subprocess.call([str(VENV_PYTHON), str(Path(__file__).resolve()), *sys.argv[1:]], env=env))


def main() -> None:
    ensure_converter_python()
    sys.path.insert(0, str(VENV_SITE))

    import logging
    import warnings

    warnings.filterwarnings("ignore", category=UserWarning)
    logging.getLogger("rvc_python").setLevel(logging.ERROR)

    import torch

    model_arg = sys.argv[1] if len(sys.argv) > 1 else str(DEFAULT_MODEL)
    model_path = Path(model_arg)
    if not model_path.is_absolute():
        model_path = (Path.cwd() / model_path) if (Path.cwd() / model_path).exists() else (REPO_ROOT / model_path)
    model_path = model_path.resolve()
    if not model_path.is_file():
        fail(f"model file not found: {model_path}")

    print(f"MODEL: {model_path} ({model_path.stat().st_size:,} bytes)")

    # 1) Load through the converter's own code path on CPU.
    try:
        from rvc_python.infer import RVCInference

        rvc = RVCInference(device="cpu:0")
        rvc.load_model(str(model_path), index_path="")
    except Exception as exc:  # noqa: BLE001 - report the real failure
        fail(f"the converter's loader raised {type(exc).__name__}: {exc}")

    vc = rvc.vc
    actual = {
        "version": getattr(vc, "version", None),
        "if_f0": getattr(vc, "if_f0", None),
        "tgt_sr": getattr(vc, "tgt_sr", None),
    }
    print(f"CONVERTER_LOAD: OK {actual}")
    if actual["version"] != "v2":
        fail(f"converter loaded version {actual['version']!r}, expected 'v2'")
    if actual["if_f0"] != 1:
        fail(f"checkpoint is not pitch-enabled: if_f0={actual['if_f0']!r}, expected 1")
    if actual["tgt_sr"] != 40000:
        fail(f"checkpoint sample rate is {actual['tgt_sr']!r}, expected 40000")

    # 2) Strict architecture check: the weights must fully match v2 f0=1.
    cpt = torch.load(str(model_path), map_location="cpu")
    weights = cpt["weight"]
    print(
        "CHECKPOINT: "
        f"version={cpt.get('version')!r} f0={cpt.get('f0')!r} sr={cpt.get('sr')!r} "
        f"info={cpt.get('info')!r} tensors={len(weights)}"
    )

    from rvc_python.modules.vc.modules import SynthesizerTrnMs768NSFsid

    config = list(cpt["config"])
    config[-3] = weights["emb_g.weight"].shape[0]  # n_spk, as get_vc does
    if config[-1] != 40000:
        fail(f"config sample rate is {config[-1]!r}, expected 40000")
    if cpt.get("version", "v2") != "v2":
        fail(f"checkpoint metadata says version {cpt.get('version')!r}, expected 'v2'")
    if cpt.get("f0", 1) != 1:
        fail(f"checkpoint metadata says f0={cpt.get('f0')!r}, expected 1")

    net = SynthesizerTrnMs768NSFsid(*config, is_half=False)
    has_enc_q = any(key.startswith("enc_q.") for key in weights)
    if not has_enc_q:
        # Saved training checkpoints omit enc_q; the converter deletes it too.
        del net.enc_q
    try:
        net.load_state_dict(weights, strict=True)
    except RuntimeError as exc:
        issues = [
            line.strip()
            for line in str(exc).splitlines()
            if line.strip().startswith(("Missing key", "Unexpected key", "size mismatch"))
        ]
        for line in issues[:10]:
            print(f"  {line}", file=sys.stderr)
        fail(f"strict v2/f0=1 weight load failed with {len(issues)} key issue(s)")

    print(
        "STRICT: OK all tensors match SynthesizerTrnMs768NSFsid "
        f"(n_spk={config[-3]}, tgt_sr={config[-1]}, f0=1)"
    )
    print("PASS: valid RVC v2 40k f0=1 checkpoint (loaded on CPU; no conversion run)")


if __name__ == "__main__":
    main()
