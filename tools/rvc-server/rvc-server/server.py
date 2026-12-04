"""
Free RVC voice-conversion server for the AI Singing Studio.

Contract expected by the app:
  GET  /models   -> { "models": ["name1", "name2", ...] }
  POST /convert  multipart: audio (file), model (str), pitch (int semitones), index_rate (0..1)
                 -> audio/wav response body

Run:  python server.py   (listens on http://127.0.0.1:7865)
"""
import io
import os
import re
import tempfile
import threading
from pathlib import Path

import soundfile as sf
from fastapi import FastAPI, File, Form, HTTPException, Request, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, Response
from starlette.concurrency import run_in_threadpool

MODELS_DIR = Path(__file__).parent / "models"
MODELS_DIR.mkdir(exist_ok=True)
MAX_AUDIO_UPLOAD_BYTES = 150 * 1024 * 1024
LOCAL_ORIGIN = re.compile(r"^https?://(localhost|127\.0\.0\.1)(:\d+)?$", re.IGNORECASE)

app = FastAPI(title="RVC Singing Studio Server")
app.add_middleware(
    CORSMiddleware,
    allow_origin_regex=LOCAL_ORIGIN.pattern,
    allow_methods=["GET", "POST"],
    allow_headers=["*"],
)


@app.middleware("http")
async def reject_non_local_browser_origins(request: Request, call_next):
    origin = request.headers.get("origin")
    if origin and not LOCAL_ORIGIN.fullmatch(origin):
        return JSONResponse(status_code=403, content={"detail": "Only Aura running on this PC can use the local converter."})
    return await call_next(request)

# Loading a model is expensive (checkpoint + HuBERT + RMVPE), so keep loaded models
# and reuse them.  Because this endpoint is async, the blocking work is pushed to a
# worker thread, so two requests can really arrive at once; these two locks keep
# that safe:
#   * _load_lock makes "load this checkpoint from disk" happen exactly once;
#   * one lock per cached model serialises conversions sharing it, because
#     RVCInference keeps per-call state (set_params) on that instance.
_load_lock = threading.Lock()
# (resolved .pth path, mtime_ns, size, index path) -> (RVCInference, its lock)
_model_cache: dict[tuple[str, int, int, str], tuple[object, threading.Lock]] = {}


def get_rvc(model: str, index_path: str) -> tuple[object, threading.Lock]:
    """Return the cached converter for ``model``, loading it only on a miss."""
    pth = MODELS_DIR / f"{model}.pth"
    try:
        stat = pth.stat()
    except OSError:
        raise HTTPException(404, f"Model '{model}' disappeared from {MODELS_DIR}") from None
    # The key includes mtime and size, so a retrained checkpoint with the same
    # name is reloaded instead of serving the old weights.
    key = (str(pth.resolve()), stat.st_mtime_ns, stat.st_size, index_path)
    with _load_lock:
        entry = _model_cache.get(key)
        if entry is None:
            from rvc_python.infer import RVCInference

            rvc = RVCInference(device="cpu:0")  # use "cuda:0" if you have an NVIDIA GPU
            rvc.load_model(str(pth), index_path=index_path)
            entry = (rvc, threading.Lock())
            _model_cache[key] = entry
            print(f"Loaded model '{model}' from disk", flush=True)
            # Drop an older generation of the same file once nothing is using it.
            for old_key, (_, old_lock) in list(_model_cache.items()):
                if old_key[0] == key[0] and old_key != key and not old_lock.locked():
                    del _model_cache[old_key]
        else:
            print(f"Reusing cached model '{model}'", flush=True)
    return entry


def list_models() -> list[str]:
    return sorted(p.stem for p in MODELS_DIR.glob("*.pth"))


@app.get("/models")
def models():
    return {
        "models": list_models(),
        "model_directory": str(MODELS_DIR.resolve()),
    }


@app.post("/convert")
async def convert(
    audio: UploadFile = File(...),
    model: str = Form(...),
    pitch: int = Form(0),
    index_rate: float = Form(0.75),
):
    if model not in list_models():
        raise HTTPException(404, f"Unknown model '{model}'. Available: {list_models()}")

    raw = await audio.read(MAX_AUDIO_UPLOAD_BYTES + 1)
    if not raw:
        raise HTTPException(400, "Empty audio file")
    if len(raw) > MAX_AUDIO_UPLOAD_BYTES:
        raise HTTPException(413, "Audio file exceeds the 150 MB limit")

    index_path = MODELS_DIR / f"{model}.index"
    rvc, model_lock = await run_in_threadpool(
        get_rvc,
        model,
        str(index_path) if index_path.is_file() else "",
    )

    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tin:
        tin.write(raw)
        in_path = tin.name
    out_path = in_path + ".out.wav"

    def convert_blocking() -> None:
        # The params live on the cached instance, so they are set and used under
        # the same lock as the inference itself.
        with model_lock:
            rvc.set_params(
                f0up_key=int(pitch),
                index_rate=max(0.0, min(1.0, float(index_rate))),
                filter_radius=3,
                rms_mix_rate=0.25,
                protect=0.33,
            )
            rvc.infer_file(in_path, out_path)

    try:
        await run_in_threadpool(convert_blocking)
        data, sr = sf.read(out_path, dtype="float32")
        buf = io.BytesIO()
        sf.write(buf, data, sr, format="WAV", subtype="PCM_16")
        return Response(content=buf.getvalue(), media_type="audio/wav")
    finally:
        for p in (in_path, out_path):
            try:
                os.unlink(p)
            except OSError:
                pass


if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="127.0.0.1", port=7865)
