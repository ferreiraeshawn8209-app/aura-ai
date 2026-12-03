#!/usr/bin/env python
"""Verify an RVC checkpoint loads through the local converter on CPU, no conversion.

Checks, in order:
  1. The converter's own loader accepts the file on CPU:
     ``RVCInference(device="cpu:0").load_model(path)`` -- the call
     ``server.py`` makes on ``POST /convert``.
  2. That model is v2, 40 kHz and pitch-enabled (``f0=1``).
  3. The weights fully match ``SynthesizerTrnMs768NSFsid`` (``strict=True``).
     The converter itself loads with ``strict=False`` and a hardcoded version,
     so it would accept a wrong file without complaint.

Usage:
  python tools/verify-rvc-model.py [path/to/model.pth]

Runs under any Python: it re-execs into the converter's venv. A relative model
path is resolved against the current directory. Exit 0 = valid, 1 = not.
"""
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
CONVERTER_DIR = REPO_ROOT / "tools" / "rvc-server" / "rvc-server"
VENV_PYTHON = CONVERTER_DIR / ".venv310" / "Scripts" / "python.exe"
DEFAULT_MODEL = CONVERTER_DIR / "models" / "vocsun_81734cbe_TEST_1_EPOCH.pth"


def fail(message):
    print(f"FAIL: {message}", file=sys.stderr)
    sys.exit(1)


def main():
    # Path compares case-insensitively on Windows, so this is no loop.
    if Path(sys.executable) != VENV_PYTHON:
        if not VENV_PYTHON.is_file():
            fail(f"converter interpreter not found at {VENV_PYTHON}")
        sys.exit(subprocess.call([str(VENV_PYTHON), str(Path(__file__).resolve()), *sys.argv[1:]]))

    import warnings

    warnings.filterwarnings("ignore", category=UserWarning)

    import torch

    try:
        from rvc_python.infer import RVCInference
        from rvc_python.modules.vc.modules import SynthesizerTrnMs768NSFsid
    except Exception as exc:  # noqa: BLE001 - report the real import failure
        fail(f"cannot import the converter's packages: {exc!r}")

    model_path = Path(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_MODEL).resolve()
    if not model_path.is_file():
        fail(f"model file not found: {model_path}")
    print(f"MODEL: {model_path} ({model_path.stat().st_size:,} bytes)")

    # 1. Load with the converter's own CPU loader.
    try:
        rvc = RVCInference(device="cpu:0")
        rvc.load_model(str(model_path), index_path="")
    except Exception as exc:  # noqa: BLE001 - report the real loader failure
        fail(f"the converter's loader raised {type(exc).__name__}: {exc}")

    vc = rvc.vc
    actual = (getattr(vc, "version", None), getattr(vc, "if_f0", None), getattr(vc, "tgt_sr", None))
    print(f"CONVERTER_LOAD: OK version={actual[0]} if_f0={actual[1]} tgt_sr={actual[2]}")
    if actual != ("v2", 1, 40000):
        fail(f"converter reports version/if_f0/tgt_sr {actual}, expected ('v2', 1, 40000)")

    # 2. Require the exact v2/f0=1 architecture, which the converter does not.
    cpt = torch.load(str(model_path), map_location="cpu")
    weights = cpt["weight"]
    config = list(cpt["config"])
    config[-3] = weights["emb_g.weight"].shape[0]  # n_spk, as get_vc does
    print(
        f"CHECKPOINT: version={cpt.get('version')!r} f0={cpt.get('f0')!r} "
        f"sr={cpt.get('sr')!r} info={cpt.get('info')!r} tensors={len(weights)}"
    )

    net = SynthesizerTrnMs768NSFsid(*config, is_half=False)
    if not any(key.startswith("enc_q.") for key in weights):
        del net.enc_q  # saved checkpoints omit enc_q; get_vc deletes it too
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
        f"STRICT: OK all tensors match SynthesizerTrnMs768NSFsid "
        f"(n_spk={config[-3]}, tgt_sr={config[-1]}, f0=1)"
    )
    print("PASS: valid RVC v2 40k f0=1 checkpoint (loaded on CPU; no conversion run)")


if __name__ == "__main__":
    main()
