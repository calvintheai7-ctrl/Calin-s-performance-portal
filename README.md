# CALVIN THE AI — Android

Kotlin + Jetpack Compose Android application shell and CI APK build.

## Build
Run `gradle assembleDebug` with JDK 17 and Android SDK 35 installed.

GitHub Actions builds the debug APK on pushes to main and uploads it as the
`CalvinTheAI-debug-apk` workflow artifact.

## Current implementation status
- Functional module navigation and filtering
- Local task list (session state)
- Chat interaction shell (not connected to an AI provider)
- Prediction, mathematics, model and security module information panels

## Not yet implemented
A production AI backend, real model provider adapters, persistent encrypted
accounts, remote task execution, dataset training pipeline, camera monitoring,
phone automation, subscriptions and deployment infrastructure. These require
separate backend services, provider credentials, Android permissions and
security review. The app does not claim these are active.
