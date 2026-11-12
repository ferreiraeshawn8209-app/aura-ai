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
from pathlib import Path

import soundfile as sf
from fastapi import FastAPI, File, Form, HTTPException, Request, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, Response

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

_rvc = None

def get_rvc():
    global _rvc
    if _rvc is None:
        from rvc_python.infer import RVCInference
        _rvc = RVCInference(device="cpu:0")  # use "cuda:0" if you have an NVIDIA GPU
    return _rvc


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

    rvc = get_rvc()
    model_path = MODELS_DIR / f"{model}.pth"
    index_path = MODELS_DIR / f"{model}.index"
    rvc.load_model(
        str(model_path),
        index_path=str(index_path) if index_path.is_file() else "",
    )
    rvc.set_params(
        f0up_key=int(pitch),
        index_rate=max(0.0, min(1.0, float(index_rate))),
        filter_radius=3,
        rms_mix_rate=0.25,
        protect=0.33,
    )

    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tin:
        tin.write(raw)
        in_path = tin.name
    out_path = in_path + ".out.wav"
    try:
        rvc.infer_file(in_path, out_path)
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
