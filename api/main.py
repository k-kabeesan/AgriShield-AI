"""Stateless AgriShield pilot API. No uploaded photos are retained or logged."""

from __future__ import annotations

import os
import secrets
import threading
import time
from collections import defaultdict, deque
from pathlib import Path

from fastapi import FastAPI, File, Form, HTTPException, Request, UploadFile
from fastapi.responses import JSONResponse
from starlette.concurrency import run_in_threadpool

from model_service import CROPS, MAX_UPLOAD_BYTES, InvalidImage, ModelRegistry, decode_image

app = FastAPI(title="AgriShield AI API", version="0.2.0", docs_url=None, redoc_url=None)
registry = ModelRegistry(Path(__file__).with_name("models"))

_rate_lock = threading.Lock()
_rate_buckets: dict[str, deque[float]] = defaultdict(deque)


def error(status: int, code: str, message: str) -> HTTPException:
    return HTTPException(status_code=status, detail={"code": code, "message": message})


def _check_rate_limit(client_ip: str) -> None:
    limit = int(os.getenv("AGRISHIELD_RATE_LIMIT_PER_MIN", "60"))
    if limit <= 0:
        return
    now = time.monotonic()
    cutoff = now - 60.0
    with _rate_lock:
        bucket = _rate_buckets[client_ip]
        while bucket and bucket[0] < cutoff:
            bucket.popleft()
        if len(bucket) >= limit:
            raise error(429, "rate_limited", "Too many requests; please wait a moment and try again")
        bucket.append(now)


def _check_api_key(request: Request) -> None:
    expected = os.getenv("AGRISHIELD_API_KEY", "").strip()
    if not expected:
        return
    provided = request.headers.get("X-API-Key", "")
    if not provided or not secrets.compare_digest(provided, expected):
        raise error(401, "unauthorized", "Valid API key required")


@app.middleware("http")
async def add_security_headers(request: Request, call_next):
    response = await call_next(request)
    response.headers["X-Content-Type-Options"] = "nosniff"
    response.headers["Cache-Control"] = "no-store"
    response.headers["X-Frame-Options"] = "DENY"
    return response


@app.get("/healthz")
def healthz():
    return {"status": "ok", "models_ready": {crop: registry.ready(crop) for crop in CROPS}}


@app.post("/v1/diagnose")
async def diagnose(request: Request, crop: str = Form(...), image: UploadFile = File(...)):
    try:
        _check_api_key(request)
        client_ip = request.client.host if request.client else "unknown"
        _check_rate_limit(client_ip)
        if crop not in CROPS:
            raise error(400, "unsupported_crop", "Choose rice, tomato, or chilli")
        if not registry.ready(crop):
            raise error(503, "model_not_ready", "This crop model is not available yet")
        if image.content_type not in ("image/jpeg", "image/png"):
            raise error(415, "unsupported_media", "Upload a JPEG or PNG photo")
        payload = await image.read(MAX_UPLOAD_BYTES + 1)
        try:
            tensor = await run_in_threadpool(decode_image, payload)
        except InvalidImage as exc:
            raise error(400, "invalid_image", str(exc)) from exc
        prediction = await run_in_threadpool(registry.predict, crop, tensor)
        return JSONResponse(prediction.__dict__)
    finally:
        await image.close()
