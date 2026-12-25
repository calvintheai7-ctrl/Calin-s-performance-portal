"""Calvin Next provider-neutral inference gateway.

This service routes chat requests to Ollama or an OpenAI-compatible endpoint.
Provider credentials remain server-side. It intentionally does not pretend to
train or own a foundation model.
"""
from __future__ import annotations

import os
from typing import Literal

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field, field_validator

APP_VERSION = "0.1.0"
PROVIDER = os.getenv("CALVIN_PROVIDER", "ollama").strip().lower()
MODEL = os.getenv("CALVIN_MODEL", "qwen2.5:7b").strip()
BASE_URL = os.getenv("CALVIN_BASE_URL", "http://127.0.0.1:11434").rstrip("/")
PROVIDER_KEY = os.getenv("CALVIN_API_KEY", "").strip()
PROVIDER_SECRET = os.getenv("CALVIN_PROVIDER_KEY", "").strip()
MAX_MESSAGES = 40
MAX_CONTENT_CHARS = 16000

app = FastAPI(title="Calvin Next API", version=APP_VERSION)


class Message(BaseModel):
    role: Literal["system", "user", "assistant"]
    content: str = Field(min_length=1, max_length=MAX_CONTENT_CHARS)


class ChatRequest(BaseModel):
    model: str | None = None
    messages: list[Message] = Field(min_length=1, max_length=MAX_MESSAGES)
    temperature: float = Field(default=0.7, ge=0, le=2)
    max_tokens: int = Field(default=1024, ge=1, le=4096)

    @field_validator("messages")
    @classmethod
    def require_user_message(cls, messages: list[Message]) -> list[Message]:
        if not any(message.role == "user" for message in messages):
            raise ValueError("At least one user message is required.")
        return messages


def require_client_key(authorization: str | None = Header(default=None)) -> None:
    """Optional in local development; mandatory when CALVIN_API_KEY is set."""
    if not PROVIDER_KEY:
        return
    expected = f"Bearer {PROVIDER_KEY}"
    if authorization is None or not __import__("hmac").compare_digest(authorization, expected):
        raise HTTPException(status_code=401, detail="A valid Calvin API key is required.")


def public_model_info() -> dict[str, object]:
    return {
        "id": MODEL,
        "provider": PROVIDER,
        "capabilities": ["chat"],
        "locally_hosted": PROVIDER == "ollama",
    }


@app.get("/health")
async def health() -> dict[str, object]:
    return {"service": "Calvin Next API", "version": APP_VERSION, "status": "ok",
            "provider": PROVIDER, "model": MODEL}


@app.get("/v1/models", dependencies=[Depends(require_client_key)])
async def models() -> dict[str, object]:
    return {"object": "list", "data": [public_model_info()]}


async def call_ollama(messages: list[dict[str, str]], temperature: float,
                      max_tokens: int) -> str:
    payload = {
        "model": MODEL,
        "messages": messages,
        "stream": False,
        "options": {"temperature": temperature, "num_predict": max_tokens},
    }
    async with httpx.AsyncClient(timeout=httpx.Timeout(120.0, connect=5.0)) as client:
        response = await client.post(f"{BASE_URL}/api/chat", json=payload)
        response.raise_for_status()
        data = response.json()
    return str(data.get("message", {}).get("content", "")).strip()


async def call_openai_compatible(messages: list[dict[str, str]], temperature: float,
                                 max_tokens: int) -> str:
    headers = {"Authorization": f"Bearer {PROVIDER_SECRET}"} if PROVIDER_SECRET else {}
    payload = {"model": MODEL, "messages": messages,
               "temperature": temperature, "max_tokens": max_tokens, "stream": False}
    async with httpx.AsyncClient(timeout=httpx.Timeout(120.0, connect=5.0)) as client:
        response = await client.post(f"{BASE_URL}/v1/chat/completions",
                                      json=payload, headers=headers)
        response.raise_for_status()
        data = response.json()
    choices = data.get("choices") or []
    if not choices:
        raise HTTPException(status_code=502, detail="Model provider returned no choices.")
    return str(choices[0].get("message", {}).get("content", "")).strip()


@app.post("/v1/chat/completions", dependencies=[Depends(require_client_key)])
async def chat_completions(request: ChatRequest) -> dict[str, object]:
    if request.model and request.model != MODEL:
        raise HTTPException(status_code=400, detail=f"Model '{request.model}' is not configured.")
    messages = [message.model_dump() for message in request.messages]
    try:
        if PROVIDER == "ollama":
            answer = await call_ollama(messages, request.temperature, request.max_tokens)
        elif PROVIDER in {"openai-compatible", "openai"}:
            answer = await call_openai_compatible(messages, request.temperature, request.max_tokens)
        else:
            raise HTTPException(status_code=500, detail="Unsupported CALVIN_PROVIDER configuration.")
    except httpx.HTTPStatusError as exc:
        raise HTTPException(status_code=502, detail="The configured model provider rejected the request.") from exc
    except httpx.RequestError as exc:
        raise HTTPException(status_code=503, detail="The configured model provider is unavailable.") from exc

    if not answer:
        raise HTTPException(status_code=502, detail="The model provider returned an empty response.")
    return {
        "id": "calvin-next-chat",
        "object": "chat.completion",
        "model": MODEL,
        "choices": [{"index": 0, "message": {"role": "assistant", "content": answer},
                     "finish_reason": "stop"}],
    }


# Creative generation: stories are model-generated; video is delegated to a configured provider.
VIDEO_CREATE_URL = os.getenv("CALVIN_VIDEO_CREATE_URL", "").strip()
VIDEO_STATUS_URL = os.getenv("CALVIN_VIDEO_STATUS_URL", "").strip()
VIDEO_PROVIDER_KEY = os.getenv("CALVIN_VIDEO_API_KEY", "").strip()
VIDEO_JOBS: dict[str, dict[str, object]] = {}


class StoryRequest(BaseModel):
    premise: str = Field(min_length=3, max_length=6000)
    genre: str = Field(default="adventure", max_length=80)
    format: Literal["outline", "short_story", "screenplay", "episode", "series_bible"] = "short_story"
    tone: str = Field(default="engaging", max_length=120)
    target_length: Literal["short", "medium", "long"] = "medium"
    continuity: list[Message] = Field(default_factory=list, max_length=20)


class VideoRequest(BaseModel):
    prompt: str = Field(min_length=5, max_length=5000)
    duration_seconds: int = Field(default=5, ge=1, le=30)
    aspect_ratio: Literal["16:9", "9:16", "1:1"] = "16:9"
    image_url: str | None = Field(default=None, max_length=2048)


@app.post("/v1/stories/generate", dependencies=[Depends(require_client_key)])
async def generate_story(request: StoryRequest) -> dict[str, object]:
    length_guide = {
        "short": "Create a concise result.",
        "medium": "Create a developed result with meaningful detail.",
        "long": "Create an expansive, detailed result. If it cannot fit, end with a clear continuation point.",
    }[request.target_length]
    instructions = (
        "You are Calvin's professional story studio. Create original, coherent fiction. "
        "Maintain character names, motivations, timeline and established continuity. "
        "Do not imitate a living author's exact style. "
        f"Format: {request.format}. Genre: {request.genre}. Tone: {request.tone}. {length_guide}"
    )
    messages = [{"role": "system", "content": instructions}]
    messages.extend(message.model_dump() for message in request.continuity)
    messages.append({"role": "user", "content": request.premise})
    try:
        if PROVIDER == "ollama":
            answer = await call_ollama(messages, 0.85, 3500)
        elif PROVIDER in {"openai-compatible", "openai"}:
            answer = await call_openai_compatible(messages, 0.85, 3500)
        else:
            raise HTTPException(status_code=500, detail="Unsupported model provider.")
    except httpx.HTTPError as exc:
        raise HTTPException(status_code=503, detail="Story model is unavailable.") from exc
    return {"format": request.format, "genre": request.genre, "content": answer, "model": MODEL}


@app.post("/v1/videos/generations", dependencies=[Depends(require_client_key)])
async def create_video(request: VideoRequest) -> dict[str, object]:
    """Submit a video job to a configured provider adapter.

    Provider URL and credential are deployment configuration. The provider
    must accept prompt, duration_seconds, aspect_ratio and optional image_url.
    """
    if not VIDEO_CREATE_URL or not VIDEO_STATUS_URL or not VIDEO_PROVIDER_KEY:
        raise HTTPException(
            status_code=503,
            detail="Video generation is not configured. Set a supported provider's create URL, status URL and API key.",
        )
    payload = request.model_dump(exclude_none=True)
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(45.0, connect=8.0)) as client:
            response = await client.post(
                VIDEO_CREATE_URL,
                json=payload,
                headers={"Authorization": f"Bearer {VIDEO_PROVIDER_KEY}"},
            )
            response.raise_for_status()
            data = response.json()
    except httpx.HTTPError as exc:
        raise HTTPException(status_code=502, detail="Video provider submission failed.") from exc
    provider_id = str(data.get("id") or data.get("job_id") or "")
    if not provider_id:
        raise HTTPException(status_code=502, detail="Video provider response did not include a job ID.")
    VIDEO_JOBS[provider_id] = {"id": provider_id, "status": "submitted", "provider": "configured-video-provider"}
    return VIDEO_JOBS[provider_id]


@app.get("/v1/videos/generations/{job_id}", dependencies=[Depends(require_client_key)])
async def get_video_job(job_id: str) -> dict[str, object]:
    if not VIDEO_STATUS_URL or not VIDEO_PROVIDER_KEY:
        raise HTTPException(status_code=503, detail="Video provider is not configured.")
    if not job_id or len(job_id) > 200 or "/" in job_id:
        raise HTTPException(status_code=400, detail="Invalid video job ID.")
    status_url = VIDEO_STATUS_URL.replace("{job_id}", job_id)
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(30.0, connect=8.0)) as client:
            response = await client.get(status_url, headers={"Authorization": f"Bearer {VIDEO_PROVIDER_KEY}"})
            response.raise_for_status()
            data = response.json()
    except httpx.HTTPError as exc:
        raise HTTPException(status_code=502, detail="Could not retrieve video job status.") from exc
    # Pass through only useful, non-secret result fields.
    result = {
        "id": job_id,
        "status": str(data.get("status", "unknown")),
        "video_url": data.get("video_url") or data.get("url") or data.get("output_url"),
        "error": data.get("error"),
    }
    VIDEO_JOBS[job_id] = result
    return result
