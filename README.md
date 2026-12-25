# CALVIN THE AI — Android

Kotlin + Jetpack Compose Android application.

## Build

Run `gradle assembleDebug` with JDK 17 and Android SDK 35 installed.

GitHub Actions is configured to build a debug APK on pushes to `main`, pull requests targeting `main`, and manual workflow dispatch. The workflow uploads `CalvinTheAI-debug-apk` for 14 days.

## Current Android app capabilities

- Jetpack Compose interface with grouped navigation: Core AI, Intelligence, Workspace, Create & Media, and Device & Settings.
- Safe-drawing and keyboard insets so content avoids the status bar, camera cutout, and system navigation areas.
- Local task and note storage using app preferences.
- Arithmetic calculator for +, -, *, /, parentheses, and decimal values.
- AI chat and AI Council requests through the configurable HTTPS CALVIN Worker endpoint.
- Speech-to-text through the Android speech-recognition activity; a completed phrase is submitted to the chat endpoint.
- Text-to-speech playback for CALVIN replies.
- File and image pickers, share sheet, server configuration, and basic device diagnostics.

## Feature boundaries

The app does not currently provide continuous background wake-word listening, guaranteed locked-screen voice activation, face identity recognition, covert camera monitoring, image understanding, model training, full autonomous device control, or real background task execution.

Prediction Lab and Business Intelligence currently open a dataset picker but do not train or analyse a model. Vision Centre selects an image but does not yet send it to a vision model. Builder and deployment tools prepare/share starter content or open the repository workflow; they do not deploy apps or websites by themselves. Night Watch is informational and does not activate the camera or microphone.

AI chat/council availability depends on the configured Worker being deployed and its AI binding/provider being configured. Do not place provider API keys in the Android app. Store secrets on the backend.

## Android permissions, privacy and battery

Microphone, camera, notification, and foreground-service permissions are declared as foundations for future consent-based functionality. Runtime permission prompts and a user-visible foreground microphone service must be implemented before any continuous microphone session is enabled. Android restricts background camera use and limits microphone access while the app is backgrounded or the screen is locked.

The current app does not start an always-running camera or microphone service, hold a wake lock, or request an unrestricted battery-optimization exemption. Speech recognition, network requests, and text-to-speech use power while actively running.

## Validation

A successful CI build and physical-device test are required before describing a release as verified. Test on the target phone, including status/navigation bars, keyboard resizing, speech-recognition availability, backend connectivity, and Android permission prompts.
