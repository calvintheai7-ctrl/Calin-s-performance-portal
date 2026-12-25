# Calvin Next — clean-slate AI platform

Calvin Next is a new product foundation. It does not reuse the previous Android chat implementation.

## Product direction

- A first-class assistant experience with reliable conversation history, streaming, tools, files and voice.
- A provider-independent inference gateway. Start with a self-hosted Ollama runtime or an OpenAI-compatible model endpoint; add and benchmark providers behind one interface.
- A modular tool runtime with explicit approval for actions that affect external systems.
- Persistent conversations and user-controlled memory, with privacy and deletion designed in from the start.
- Android and web clients built against the same versioned API.

## Important model reality

The first release uses existing foundation models through a routing layer. This creates a better assistant product, not a newly trained foundation model. Training a competitive base model from scratch would require substantial datasets, specialist infrastructure and a large compute budget. Calvin Next will earn the right to train or fine-tune a model through measured evaluations and curated data.

## Repository layout

- `backend/`: independent API and inference gateway.
- `docs/`: architecture, security and evaluation decisions.
- `android/` and `web/`: future clients; do not copy the old UI forward.

## Local backend

Python 3.11+:

```bash
cd calvin-next/backend
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
CALVIN_PROVIDER=ollama CALVIN_MODEL=qwen2.5:7b uvicorn app.main:app --reload
```

Ollama must be running separately with the selected model pulled. For an OpenAI-compatible endpoint, set `CALVIN_PROVIDER=openai-compatible`, `CALVIN_BASE_URL`, `CALVIN_MODEL`, and `CALVIN_API_KEY`.

Set `CALVIN_API_KEY` for any shared or deployed environment. Never commit provider credentials.

## Status

This branch is the first clean foundation, not a finished product or trained model. Each capability must be implemented, tested and demonstrated before being called complete.
