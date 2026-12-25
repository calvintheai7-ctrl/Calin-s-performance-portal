# CALVIN local-first intelligence plan

## Product requirement
CALVIN must be able to answer basic prompts without a third-party AI API key or a network connection. The Android application owns the user experience, local memory, policy checks, tool registry, task planning, and inference lifecycle.

## Runtime direction
Use Google's current LiteRT-LM Android/Kotlin runtime for on-device generative inference, rather than the older MediaPipe LLM Inference API (now maintenance-only). The model is a separately versioned, quantized local model package. The app must verify the package checksum, available storage and memory before loading it, and offer CPU/GPU fallback where supported.

## Device tiers
- Entry-level phones: small quantized model, short context, basic chat and summarization.
- Mid-range phones: larger quantized model if memory and thermal headroom permit.
- Higher-end phones: larger model, longer context and multimodal capabilities when supported.

The app must detect device capability instead of assuming every Infinix model has the same RAM, chipset or accelerator.

## Packaging
Do not silently add a half-gigabyte or multi-gigabyte model to the base APK. Keep the runtime in the APK and provide a clearly labelled first-run model pack install, with progress, pause/resume, free-space checks, checksum verification and offline use after installation. This avoids an oversized APK while still making inference local and independent of an AI provider account.

## Honest capability boundaries
A compact on-device model can be private and useful but cannot be represented as more capable than frontier cloud models without benchmark evidence. AI Council, autonomous multi-step execution, live web research, large-scale coding and remote deployment require additional local tools, user permissions, and/or network services. No feature should claim success until its action is actually executed and verified.

## Acceptance tests
1. Airplane-mode chat works after model pack installation.
2. No provider API key is required for local chat.
3. App reports model name, model version, memory tier and runtime status.
4. Unsupported devices receive a clear explanation rather than a crash.
5. Model package integrity is checked before loading.
6. Tool actions require explicit approval for external side effects.
7. Chat history and local notes persist on-device and can be deleted by the user.
