# CALVIN AI Core — zero-budget deployment

This Worker uses Cloudflare Workers AI, not a paid API key. The default model is OpenAI GPT-OSS 120B hosted by Cloudflare. Cloudflare currently documents a free Workers AI allocation of 10,000 Neurons/day; requests stop when the free allowance or model limits are reached. There is no paid fallback and no billing upgrade is required for this configuration.

## Deploy from the Cloudflare dashboard

1. Sign in to Cloudflare and open **Workers & Pages**.
2. Create a Worker named **calvin-the-ai-core**.
3. Open **Edit code**, replace the starter code with the complete contents of `worker.js`, and deploy.
4. In the Worker settings, add the **Workers AI** binding with variable name **AI**.
5. Deploy again. Open the Worker URL and add `/health`; it should return status `ok`.
6. Copy the Worker URL. In the CALVIN website, paste it into **Calvin backend URL** and save.

No model API key is required. Do not add a payment method or upgrade the Cloudflare plan. If the dashboard asks to enable paid billing, stop and do not continue.

## Endpoints

- `GET /health`
- `POST /v1/chat` with `{"message":"...","history":[]}`
- `POST /v1/council` with `{"message":"..."}`

The Council uses four model calls, so it consumes more of the daily free allocation than a normal chat response. Per-IP throttling is best-effort and is not a substitute for account authentication; do not publish the endpoint widely until stronger abuse controls are added.

## Honest limitations

- Cloudflare's free allocation is capped and can change.
- This first version does not yet provide durable cross-device memory, live web search, or phone automation.
- Chat history is supplied by the website; it is not long-term server memory.
- The model is a capable hosted open model, not a guarantee of parity with premium proprietary models.
