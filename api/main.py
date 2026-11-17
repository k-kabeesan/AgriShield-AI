"""Stateless AgriShield pilot API. No uploaded photos are retained or logged."""

from pathlib import Path

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import JSONResponse

from model_service import CROPS, MAX_UPLOAD_BYTES, InvalidImage, ModelRegistry, decode_image

app = FastAPI(title="AgriShield AI API", version="0.1.0", docs_url=None, redoc_url=None)
registry = ModelRegistry(Path(__file__).with_name("models"))


def error(status: int, code: str, message: str) -> HTTPException:
    return HTTPException(status_code=status, detail={"code": code, "message": message})


@app.get("/healthz")
def healthz():
    return {"status": "ok", "models_ready": {crop: registry.ready(crop) for crop in CROPS}}


@app.post("/v1/diagnose")
async def diagnose(crop: str = Form(...), image: UploadFile = File(...)):
    try:
        if crop not in CROPS:
            raise error(400, "unsupported_crop", "Choose rice, tomato, or chilli")
        if not registry.ready(crop):
            raise error(503, "model_not_ready", "This crop model is not available yet")
        if image.content_type not in ("image/jpeg", "image/png"):
            raise error(415, "unsupported_media", "Upload a JPEG or PNG photo")
        payload = await image.read(MAX_UPLOAD_BYTES + 1)
        try:
            tensor = decode_image(payload)
        except InvalidImage as exc:
            raise error(400, "invalid_image", str(exc)) from exc
        prediction = registry.predict(crop, tensor)
        return JSONResponse(prediction.__dict__)
    finally:
        await image.close()
