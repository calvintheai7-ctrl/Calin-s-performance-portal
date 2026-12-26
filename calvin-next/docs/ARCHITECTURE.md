# Calvin Next architecture

## Principles

1. **One API, multiple clients.** Android and web use the same authenticated, versioned backend.
2. **Provider independence.** The application talks to a model gateway, never directly to a vendor SDK.
3. **Evidence over model hype.** Model quality is measured on a fixed evaluation set for reasoning, coding, instruction following, latency, cost and safety.
4. **Tools are capabilities, not claims.** A tool is advertised only when implemented; side-effecting tools require explicit user approval.
5. **Privacy by default.** Secrets stay server-side. Conversation retention, memory and deletion are explicit product controls.
6. **Graceful degradation.** If a provider is unavailable, report that clearly; never fabricate an answer or pretend a tool ran.

## Runtime

```
Android / Web
     |
     v
Calvin API (auth, validation, rate limits, conversation service)
     |
     v
Model Gateway ---- provider adapters ---- Ollama / OpenAI-compatible / future providers
     |
     +---- Tool registry (allow-listed, approval-gated)
     |
     +---- Conversation store and user-controlled memory
     |
     +---- Evaluation and telemetry (privacy-minimised)
```

## Model strategy

- Initial milestone: make one reliable provider adapter work end-to-end.
- Next: add at least two candidate models and route by task, device/network availability and measured quality.
- Build a versioned evaluation set from synthetic and permissioned examples. Track exact model IDs, prompts, scores, latency and token usage.
- Fine-tune only when evaluation identifies a repeatable gap and the training data is licensed, consented and quality checked.
- A genuinely new foundation model is a separate research programme; it is not implied by this app or API.

## API contract (initial)

- `GET /health`: service and configured provider status.
- `GET /v1/models`: configured model identity and capabilities.
- `POST /v1/chat/completions`: OpenAI-style non-streaming chat request, provider-neutral response.
- `GET /docs`: development API documentation; disable or protect it in production.

## Security baseline

- Require `CALVIN_API_KEY` outside local development.
- Keep provider keys on the server; never put them in Android assets or web bundles.
- Restrict CORS to known app origins.
- Apply request-size, message-count and output-token limits.
- Treat model output and retrieved content as untrusted.
- Never execute generated code or external actions automatically.
- Add per-user identity, durable storage, deletion and audit controls before public launch.
