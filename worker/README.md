# CALVIN AI Core — zero-budget deployment

This Worker uses Cloudflare Workers AI with `@cf/zai-org/glm-4.7-flash`, which Cloudflare lists as available on Workers Free. The free allocation is 10,000 Neurons per day across AI usage. It is shared and resets daily; when exhausted, requests fail until reset. Do not upgrade or add a payment method.

## Dashboard deployment

1. Open Cloudflare **Workers & Pages**.
2. Create a Worker named **calvin-the-ai-core**.
3. Choose **Edit code**, replace the starter code with the complete contents of `worker.js`, then deploy.
4. In Worker settings, add a **Workers AI** binding with variable name **AI**.
5. Deploy again. Visit the Worker URL plus `/health`; it should return status `ok` and the model ID.
6. Copy the Worker URL. In the CALVIN website, paste it into **Calvin backend URL** and save.

No model API key is required. Do not add a payment method or upgrade. If Cloudflare asks you to enable paid billing, stop.

## Endpoints

- `GET /health`
- `POST /v1/chat` with `{"message":"...","history":[]}`
- `POST /v1/council` with `{"message":"..."}`

Council makes four model calls and uses more of the shared daily allowance than ordinary chat. Use it sparingly on Free.

## Limitations

- Free usage and model availability are subject to Cloudflare's current terms.
- This version does not yet provide durable cross-device memory, live web search, or phone automation.
- Website chat history is sent by the browser; it is not durable server-side memory.
- This model is capable, but is not guaranteed to match premium proprietary models.
- Basic per-IP throttling is best-effort, not full account authentication.
