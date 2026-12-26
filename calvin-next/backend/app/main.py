"""Calvin Next API: guarded model gateway and creative-generation adapters."""
from __future__ import annotations

import hmac
import json
from contextlib import contextmanager
import os
import sqlite3
from pathlib import Path
from typing import Literal
from urllib.parse import quote

import httpx
from fastapi import Depends, FastAPI, Header, HTTPException
from pydantic import BaseModel, Field, field_validator

APP_VERSION = "0.2.0"
PROVIDER = os.getenv("CALVIN_PROVIDER", "ollama").strip().lower()
MODEL = os.getenv("CALVIN_MODEL", "qwen2.5:7b").strip()
BASE_URL = os.getenv("CALVIN_BASE_URL", "http://127.0.0.1:11434").rstrip("/")
CLIENT_KEY = os.getenv("CALVIN_API_KEY", "").strip()
PROVIDER_SECRET = os.getenv("CALVIN_PROVIDER_KEY", "").strip()
VIDEO_CREATE_URL = os.getenv("CALVIN_VIDEO_CREATE_URL", "").strip()
VIDEO_STATUS_URL = os.getenv("CALVIN_VIDEO_STATUS_URL", "").strip()
VIDEO_PROVIDER_KEY = os.getenv("CALVIN_VIDEO_API_KEY", "").strip()
DATABASE_PATH = os.getenv("CALVIN_DATABASE_PATH", "calvin_jobs.sqlite3")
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
        if not any(m.role == "user" for m in messages):
            raise ValueError("At least one user message is required.")
        return messages


class StoryRequest(BaseModel):
    premise: str = Field(min_length=3, max_length=6000)
    genre: str = Field(default="adventure", min_length=1, max_length=80)
    format: Literal["outline", "short_story", "screenplay", "episode", "series_bible"] = "short_story"
    tone: str = Field(default="engaging", max_length=120)
    target_length: Literal["short", "medium", "long"] = "medium"
    continuity: list[Message] = Field(default_factory=list, max_length=20)


class VideoRequest(BaseModel):
    prompt: str = Field(min_length=5, max_length=5000)
    duration_seconds: int = Field(default=5, ge=1, le=30)
    aspect_ratio: Literal["16:9", "9:16", "1:1"] = "16:9"
    image_url: str | None = Field(default=None, max_length=2048)


def require_client_key(authorization: str | None = Header(default=None)) -> None:
    if CLIENT_KEY and not hmac.compare_digest(authorization or "", f"Bearer {CLIENT_KEY}"):
        raise HTTPException(status_code=401, detail="A valid Calvin API key is required.")


def public_model_info() -> dict[str, object]:
    return {"id": MODEL, "provider": PROVIDER, "capabilities": ["chat", "stories"],
            "locally_hosted": PROVIDER == "ollama"}


@contextmanager
def db():
    conn = sqlite3.connect(DATABASE_PATH, timeout=10)
    conn.row_factory = sqlite3.Row
    try:
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def init_db():
    with db() as conn:
        conn.execute("""CREATE TABLE IF NOT EXISTS video_jobs (
            id TEXT PRIMARY KEY, status TEXT NOT NULL, video_url TEXT, error TEXT,
            created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
        )""")


@app.on_event("startup")
def startup():
    init_db()


@app.get("/health")
async def health() -> dict[str, object]:
    return {"service": "Calvin Next API", "version": APP_VERSION, "status": "ok",
            "provider": PROVIDER, "model": MODEL,
            "video_configured": bool(VIDEO_CREATE_URL and VIDEO_STATUS_URL and VIDEO_PROVIDER_KEY)}


@app.get("/v1/models", dependencies=[Depends(require_client_key)])
async def models() -> dict[str, object]:
    return {"object": "list", "data": [public_model_info()]}


async def provider_request(path: str, payload: dict, timeout: float = 120.0) -> dict:
    headers = {"Authorization": f"Bearer {PROVIDER_SECRET}"} if PROVIDER_SECRET else {}
    async with httpx.AsyncClient(timeout=httpx.Timeout(timeout, connect=8.0)) as client:
        response = await client.post(f"{BASE_URL}{path}", json=payload, headers=headers)
        response.raise_for_status()
        try:
            return response.json()
        except (ValueError, json.JSONDecodeError) as exc:
            raise HTTPException(status_code=502, detail="Model provider returned invalid JSON.") from exc


async def call_model(messages: list[dict[str, str]], temperature: float, max_tokens: int) -> str:
    if not MODEL or not BASE_URL:
        raise HTTPException(status_code=500, detail="Model provider configuration is incomplete.")
    if PROVIDER == "ollama":
        data = await provider_request("/api/chat", {
            "model": MODEL, "messages": messages, "stream": False,
            "options": {"temperature": temperature, "num_predict": max_tokens},
        })
        answer = data.get("message", {}).get("content", "")
    elif PROVIDER in {"openai-compatible", "openai"}:
        data = await provider_request("/v1/chat/completions", {
            "model": MODEL, "messages": messages, "temperature": temperature,
            "max_tokens": max_tokens, "stream": False,
        })
        choices = data.get("choices") or []
        answer = choices[0].get("message", {}).get("content", "") if choices else ""
    else:
        raise HTTPException(status_code=500, detail="Unsupported CALVIN_PROVIDER configuration.")
    if not isinstance(answer, str) or not answer.strip():
        raise HTTPException(status_code=502, detail="Model provider returned an empty response.")
    return answer.strip()


def provider_error(exc: httpx.HTTPStatusError) -> HTTPException:
    # Do not leak provider response bodies, credentials, or infrastructure details.
    return HTTPException(status_code=502, detail="The configured AI provider rejected the request.")


@app.post("/v1/chat/completions", dependencies=[Depends(require_client_key)])
async def chat_completions(request: ChatRequest) -> dict[str, object]:
    if request.model and request.model != MODEL:
        raise HTTPException(status_code=400, detail="Requested model is not configured.")
    try:
        answer = await call_model([m.model_dump() for m in request.messages],
                                  request.temperature, request.max_tokens)
    except httpx.HTTPStatusError as exc:
        raise provider_error(exc) from exc
    except httpx.RequestError as exc:
        raise HTTPException(status_code=503, detail="The configured AI provider is unavailable.") from exc
    return {"id": "calvin-next-chat", "object": "chat.completion", "model": MODEL,
            "choices": [{"index": 0, "message": {"role": "assistant", "content": answer},
                         "finish_reason": "stop"}]}


@app.post("/v1/stories/generate", dependencies=[Depends(require_client_key)])
async def generate_story(request: StoryRequest) -> dict[str, object]:
    length = {"short": "concise", "medium": "developed with meaningful detail",
              "long": "expansive and detailed; end with a clear continuation point if needed"}[request.target_length]
    system = ("You are Calvin's professional story studio. Write original, coherent fiction. "
              "Maintain continuity of names, motivations, and timeline. Do not imitate a living author's exact style. "
              f"Format: {request.format}; genre: {request.genre}; tone: {request.tone}; length: {length}.")
    messages = [{"role": "system", "content": system}]
    messages.extend(m.model_dump() for m in request.continuity)
    messages.append({"role": "user", "content": request.premise})
    try:
        content = await call_model(messages, 0.85, 3500)
    except httpx.HTTPStatusError as exc:
        raise provider_error(exc) from exc
    except httpx.RequestError as exc:
        raise HTTPException(status_code=503, detail="The story model is unavailable.") from exc
    return {"format": request.format, "genre": request.genre, "content": content, "model": MODEL}


def video_ready():
    if not (VIDEO_CREATE_URL.startswith(("https://", "http://")) and
            VIDEO_STATUS_URL.startswith(("https://", "http://")) and VIDEO_PROVIDER_KEY):
        raise HTTPException(status_code=503, detail="Video generation is not configured on this server.")


@app.post("/v1/videos/generations", dependencies=[Depends(require_client_key)])
async def create_video(request: VideoRequest) -> dict[str, object]:
    video_ready()
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(60.0, connect=10.0)) as client:
            response = await client.post(VIDEO_CREATE_URL, json=request.model_dump(exclude_none=True),
                                         headers={"Authorization": f"Bearer {VIDEO_PROVIDER_KEY}"})
            response.raise_for_status()
            data = response.json()
    except httpx.HTTPStatusError as exc:
        raise HTTPException(status_code=502, detail="Video provider rejected the generation request.") from exc
    except (httpx.RequestError, ValueError) as exc:
        raise HTTPException(status_code=502, detail="Video provider could not be reached or returned invalid data.") from exc
    job_id = str(data.get("id") or data.get("job_id") or "")
    if not job_id or len(job_id) > 200:
        raise HTTPException(status_code=502, detail="Video provider did not return a valid job ID.")
    with db() as conn:
        conn.execute("INSERT OR REPLACE INTO video_jobs(id,status,video_url,error,updated_at) VALUES(?,?,?,?,CURRENT_TIMESTAMP)",
                     (job_id, "submitted", None, None))
    return {"id": job_id, "status": "submitted"}


@app.get("/v1/videos/generations/{job_id}", dependencies=[Depends(require_client_key)])
async def get_video_job(job_id: str) -> dict[str, object]:
    video_ready()
    if not job_id or len(job_id) > 200:
        raise HTTPException(status_code=400, detail="Invalid video job ID.")
    with db() as conn:
        row = conn.execute("SELECT * FROM video_jobs WHERE id=?", (job_id,)).fetchone()
    if row is None:
        raise HTTPException(status_code=404, detail="Video job not found.")
    status_url = VIDEO_STATUS_URL.replace("{job_id}", quote(job_id, safe=""))
    try:
        async with httpx.AsyncClient(timeout=httpx.Timeout(30.0, connect=8.0)) as client:
            response = await client.get(status_url, headers={"Authorization": f"Bearer {VIDEO_PROVIDER_KEY}"})
            response.raise_for_status()
            data = response.json()
    except httpx.HTTPStatusError as exc:
        raise HTTPException(status_code=502, detail="Video provider could not return job status.") from exc
    except (httpx.RequestError, ValueError) as exc:
        raise HTTPException(status_code=502, detail="Video provider status service is unavailable.") from exc
    status = str(data.get("status") or "unknown")[:80]
    video_url = data.get("video_url") or data.get("url") or data.get("output_url")
    error = str(data.get("error"))[:1000] if data.get("error") else None
    with db() as conn:
        conn.execute("UPDATE video_jobs SET status=?,video_url=?,error=?,updated_at=CURRENT_TIMESTAMP WHERE id=?",
                     (status, video_url, error, job_id))
    return {"id": job_id, "status": status, "video_url": video_url, "error": error}
