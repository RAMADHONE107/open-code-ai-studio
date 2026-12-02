# OPEN CODE STUDIO

**Your Open Source AI Development Workspace**

Open Code Studio is an open-source Android AI development studio and multi-agent workbench inspired by the ergonomics of Google AI Studio. It gives developers a clean, dark-first workspace to test prompts across multiple AI providers, build and preview multi-file apps, manage reusable prompt libraries, and connect real external coding/autonomous agents like **OpenCode** and **Hermes Agent**.

---

## Core Features

1. **AI Playground & Run Settings Panel**
   - Streaming responses, system instructions, Temperature, Top-P, Top-K, Max Output Tokens, Safety presets, Structured JSON mode, Function Calling hints, A/B prompt comparison, re-run, and Markdown export.
   - Multimodal attachments via zero-permission Android Photo Picker (images) and Storage Access Framework (code/text/JSON files).
2. **Multi-Provider Adapter Architecture**
   - Built-in **Google Gemini** (via Firebase AI Logic + App Check)
   - **OpenAI API**, **Anthropic Messages API**, **OpenRouter**
   - Local self-hosted **Ollama** (`/api/chat` & `/api/tags`), **LM Studio**, and **Custom OpenAI-compatible** endpoints.
3. **External Agent Integrations**
   - **OpenCode Server (`opencode serve`)**: Official REST & session adapter (`GET /session/status`, `GET /session`, `POST /session`, `POST /session/:id/message`) with HTTP Basic/Bearer auth.
   - **Hermes Agent (`NousResearch/hermes-agent`)**: Official API server adapter (`GET /health`, `GET /v1/models`, `GET /api/sessions`, `POST /v1/chat/completions` streaming SSE).
   - **Custom HTTP Agent Adapter**: Extensible adapter interface in `com.example.agents`.
4. **Build Studio**
   - Multi-file project workspace with AI generation, file explorer, monospace code editor, AI Edit / Explain / Debug / Refactor actions, live HTML/JS/CSS `WebView` preview, and `.zip` export.
5. **Prompt Library, Projects & History**
   - Categorized, tagged prompts with JSON import/export and 1-tap loading into the Playground.
6. **Zero-Trust Security**
   - Google Sign-In via Jetpack Credential Manager (`GetSignInWithGoogleOption`).
   - Per-user Firestore isolation enforced by hardened security rules (`firestore.rules`).
   - Third-party provider API keys and agent credentials encrypted at rest using **Android Keystore AES-256-GCM** (`EncryptedSecretVault`) and never written to Firestore.

---

## Local Installation & Development Guide

### Prerequisites
- JDK 17+ / Android SDK (API 36)
- Optional local AI & agent servers:
  - **Ollama**: `ollama serve` (default Android emulator host URL: `http://10.0.2.2:11434`)
  - **LM Studio**: Local Server on port `1234` (`http://10.0.2.2:1234/v1`)
  - **OpenCode**: `opencode serve --port 4096 --hostname 0.0.0.0` (`http://10.0.2.2:4096`)
  - **Hermes Agent**: `hermes gateway` / API server on port `8000` (`http://10.0.2.2:8000`)

### Build & Run
```bash
gradle :app:assembleDebug
```

### Run Firestore Rules Tests
```bash
firebase emulators:start --only firestore --project demo-no-project &
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

---

## Architecture Overview
- `com.example.ui.*` — Jetpack Compose Material 3 dark-first responsive UI (adaptive drawer/rail + collapsible Run Settings panel)
- `com.example.viewmodel.*` — StateFlow MVVM (`StudioViewModel`)
- `com.example.ai.*` — Multi-provider SSE / NDJSON / Firebase AI Logic router
- `com.example.agents.*` — Isolated OpenCode, Hermes Agent, and Custom HTTP adapters
- `com.example.data.*` — Firestore repository, DataStore preferences, and ZIP/Markdown export
- `com.example.security.*` — Android Keystore AES-256-GCM credential vault
