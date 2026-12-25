---
title: CALVIN THE AI
emoji: 🧠
colorFrom: blue
colorTo: cyan
sdk: docker
app_port: 7860
pinned: false
---

# CALVIN THE AI — private self-hosted inference

This Space runs CALVIN's FastAPI backend and a local Ollama model. It does not require an external AI-provider API key.

## Deploy

Create a **private Docker Space** in your own Hugging Face account. Copy the contents of this directory to the Space repository root, and copy the project's `backend/` directory beside the Dockerfile (the Dockerfile expects `backend/requirements.txt` and `backend/app/`).

The container downloads `qwen2.5:3b` on first startup. This can take time and uses the Space's available disk and memory. Free CPU hardware is suitable only for a slow prototype; it is not frontier-level intelligence or guaranteed always-on GPU inference. GPU upgrades and their quotas/prices are controlled by the hosting provider.

## API

- `GET /health`
- `POST /v1/chat` with `{"message":"Hello CALVIN"}`
- `POST /v1/council` with `{"message":"Assess this plan"}`

## Important security status

The current API has no user authentication or durable user database. Keep this Space private and do not connect it to sensitive data or expose it as a public service until authentication, authorization, rate limiting, persistent storage and network-level SSRF protections are implemented and reviewed. Opportunity scans are heuristic leads only; get explicit site-owner permission before making changes.
