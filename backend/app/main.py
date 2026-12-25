"""CALVIN self-hosted inference and public-site opportunity analysis API.

This service uses a locally hosted Ollama model; it requires no third-party
AI API key. Deploy only on infrastructure you control and put it behind HTTPS
and authentication before exposing it to the internet.
"""
from __future__ import annotations

import asyncio
import os
import re
from datetime import datetime, timezone
from typing import Any
from urllib.parse import urlparse

import httpx
from apscheduler.schedulers.asyncio import AsyncIOScheduler
from bs4 import BeautifulSoup
from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field

OLLAMA_URL = os.getenv("OLLAMA_URL", "http://localhost:11434").rstrip("/")
MODEL = os.getenv("CALVIN_MODEL", "qwen2.5:3b")
app = FastAPI(title="CALVIN Intelligence Core", version="0.1.0")
app.add_middleware(CORSMiddleware, allow_origins=os.getenv("ALLOWED_ORIGINS", "http://localhost").split(","), allow_methods=["GET", "POST"], allow_headers=["*"])
scheduler = AsyncIOScheduler(timezone="UTC")
opportunity_targets: set[str] = set()
opportunity_findings: list[dict[str, Any]] = []

class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=12000)
    history: list[dict[str, str]] = Field(default_factory=list, max_length=30)

class TargetRequest(BaseModel):
    url: str = Field(min_length=8, max_length=2048)

async def model_generate(prompt: str) -> str:
    try:
        async with httpx.AsyncClient(timeout=120) as client:
            response = await client.post(f"{OLLAMA_URL}/api/generate", json={"model": MODEL, "prompt": prompt, "stream": False})
            response.raise_for_status()
            return str(response.json().get("response", "")).strip()
    except httpx.HTTPError as exc:
        raise HTTPException(503, f"Local model is not ready ({MODEL}). Start Ollama and pull the model.") from exc

@app.on_event("startup")
async def startup() -> None:
    scheduler.add_job(scan_all, "interval", hours=24, id="opportunity-scan", replace_existing=True)
    scheduler.start()

@app.on_event("shutdown")
async def shutdown() -> None:
    scheduler.shutdown(wait=False)

@app.get("/health")
async def health() -> dict[str, Any]:
    model_ready = False
    try:
        async with httpx.AsyncClient(timeout=3) as client:
            response = await client.get(f"{OLLAMA_URL}/api/tags")
            model_ready = response.is_success and any(x.get("name", "").startswith(MODEL) for x in response.json().get("models", []))
    except httpx.HTTPError:
        pass
    return {"service": "CALVIN Intelligence Core", "status": "ok", "model": MODEL, "model_ready": model_ready, "targets": len(opportunity_targets), "utc": datetime.now(timezone.utc).isoformat()}

@app.post("/v1/chat")
async def chat(req: ChatRequest) -> dict[str, str]:
    history = "\n".join(f"{m.get('role','user')}: {m.get('content','')[:4000]}" for m in req.history[-20:])
    prompt = ("You are CALVIN, a careful, capable assistant. Be clear about uncertainty. "
              "Never claim to have performed actions you did not perform. Ask permission before external side effects.\n"
              f"{history}\nuser: {req.message}\nCALVIN:")
    return {"answer": await model_generate(prompt), "model": MODEL}

@app.post("/v1/council")
async def council(req: ChatRequest) -> dict[str, Any]:
    question = req.message
    prompts = [
        ("Analyst", "Analyse the problem, assumptions and evidence."),
        ("Skeptic", "Challenge the proposed answer. Find risks, missing facts and counterexamples."),
        ("Strategist", "Propose a practical, prioritised solution and next steps."),
    ]
    results = []
    for role, instruction in prompts:
        results.append({"role": role, "response": await model_generate(f"{instruction}\nQuestion: {question}")})
    synthesis = await model_generate("Synthesize these perspectives. Separate established facts from assumptions and give a balanced recommendation:\n" +
                                     "\n".join(f"{x['role']}: {x['response']}" for x in results))
    return {"perspectives": results, "synthesis": synthesis, "model": MODEL}

def normalize_public_url(raw: str) -> str:
    parsed = urlparse(raw)
    if parsed.scheme not in ("http", "https") or not parsed.hostname:
        raise HTTPException(400, "Provide a valid public http(s) URL.")
    if parsed.username or parsed.password:
        raise HTTPException(400, "URLs containing credentials are not allowed.")
    host = parsed.hostname.lower()
    if host in {"localhost", "127.0.0.1", "::1"} or host.endswith(".local"):
        raise HTTPException(400, "Private/local targets are not allowed.")
    return raw

async def scan_one(url: str) -> dict[str, Any]:
    headers = {"User-Agent": "CALVIN-Opportunity-Research/0.1 (+public-site quality audit)"}
    findings: list[str] = []
    status = None
    try:
        async with httpx.AsyncClient(timeout=15, follow_redirects=True, headers=headers) as client:
            response = await client.get(url)
            status = response.status_code
            if status >= 400:
                findings.append(f"Homepage returned HTTP {status}.")
            soup = BeautifulSoup(response.text[:2_000_000], "html.parser")
            title = soup.title.get_text(" ", strip=True) if soup.title else ""
            if not title:
                findings.append("No document title was detected.")
            if not soup.find("meta", attrs={"name": re.compile("^description$", re.I)}):
                findings.append("No meta description was detected.")
            if not soup.find("meta", attrs={"name": re.compile("^viewport$", re.I)}):
                findings.append("No viewport meta tag was detected.")
            if not soup.find("h1"):
                findings.append("No H1 heading was detected.")
            broken: list[str] = []
            for link in soup.find_all("a", href=True)[:30]:
                href = link.get("href", "")
                if href.startswith(("http://", "https://")) and urlparse(href).hostname == urlparse(url).hostname:
                    try:
                        head = await client.head(href)
                        if head.status_code >= 400:
                            broken.append(href)
                    except httpx.HTTPError:
                        pass
            if broken:
                findings.append(f"{len(broken)} same-site links failed a HEAD check (sample: {broken[:5]}).")
            return {"url": url, "checked_at": datetime.now(timezone.utc).isoformat(), "http_status": status,
                    "title": title, "findings": findings, "checked_links": min(30, len(soup.find_all("a", href=True)))}
    except httpx.HTTPError as exc:
        return {"url": url, "checked_at": datetime.now(timezone.utc).isoformat(), "http_status": status,
                "findings": [f"Could not fetch public page: {type(exc).__name__}"], "checked_links": 0}

async def scan_all() -> None:
    for url in list(opportunity_targets):
        finding = await scan_one(url)
        opportunity_findings.insert(0, finding)
    del opportunity_findings[100:]

@app.post("/v1/opportunities/targets")
async def add_target(req: TargetRequest) -> dict[str, Any]:
    url = normalize_public_url(req.url)
    opportunity_targets.add(url)
    return {"added": url, "target_count": len(opportunity_targets)}

@app.post("/v1/opportunities/scan")
async def scan_target(req: TargetRequest) -> dict[str, Any]:
    url = normalize_public_url(req.url)
    finding = await scan_one(url)
    opportunity_findings.insert(0, finding)
    del opportunity_findings[100:]
    return finding

@app.get("/v1/opportunities")
async def opportunities() -> dict[str, Any]:
    return {"targets": sorted(opportunity_targets), "findings": opportunity_findings[:50],
            "note": "Automated checks are heuristic leads, not proof of defects. Obtain owner authorization before changing any website."}
