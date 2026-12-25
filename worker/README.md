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

Council now uses one model call (instead of four) and has a 1,000-token output cap. Ordinary chat has a 700-token output cap and sends at most eight recent history messages, trimmed to 1,200 characters each. These limits reduce compute use while keeping room for useful answers.

## Limitations

- Free usage and model availability are subject to Cloudflare's current terms.
- This version does not yet provide durable cross-device memory, live web search, or phone automation.
- Website chat history is sent by the browser; it is not durable server-side memory.
- This model is capable, but is not guaranteed to match premium proprietary models.
- Basic per-IP throttling is best-effort, not full account authentication.


## AI provider plugins

The website includes a provider directory for OpenAI API, Groq, OpenRouter, Together AI, Cerebras, and DeepSeek. The Worker exposes `GET /v1/plugins` and `POST /v1/plugin-chat`. These providers use fixed, allowlisted API base URLs; the browser cannot supply arbitrary upstream URLs. Both plugin endpoints now require `Authorization: Bearer <CALVIN_ACCESS_TOKEN>`. Without this secret, plugin access is closed (401).

Before enabling plugins, generate a long random owner token (at least 32 random bytes) and add it as the Cloudflare Worker secret `CALVIN_ACCESS_TOKEN`. The client must send it in the `Authorization: Bearer ...` header to both plugin endpoints. Do not put this token in public source code or share it in chat. Then create each provider API key and add the matching Cloudflare Worker secret (for example `GROQ_API_KEY` or `OPENROUTER_API_KEY`) under Worker → Settings → Variables and Secrets. Optional model overrides are ordinary Worker variables such as `GROQ_MODEL`. Never paste API keys into the website. API usage may cost money or be subject to provider quotas; the existing Cloudflare Workers AI model remains the default and no external provider is required.

The ChatGPT subscription itself cannot be connected as an API. OpenAI API access is separate from ChatGPT and may incur charges. The Worker keeps provider keys server-side and protects plugin endpoints with the owner token. The website client must be updated to store the owner token safely and send the Bearer header; until that client update and the Worker deployment are complete, plugin requests will be rejected. This is a security boundary, not a substitute for authentication on the public chat endpoints.
