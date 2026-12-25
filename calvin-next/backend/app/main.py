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
