# External AI Provider & Agent Integration Documentation

## 1. OpenCode Server Adapter (`OpenCodeServerAdapter`)
- **Upstream**: `opencode serve --port 4096 --hostname 0.0.0.0`
- **Authentication**: Optional HTTP Basic Auth (`OPENCODE_SERVER_USERNAME` / `OPENCODE_SERVER_PASSWORD`) or Bearer Token stored in Android Keystore (`EncryptedSecretVault`).
- **Endpoints**:
  - `GET /session/status` — Health & runtime status check
  - `GET /session` — Discover active remote coding sessions
  - `POST /session` — Create a new coding session (`{"title": "..."}`)
  - `POST /session/:sessionID/message` — Send prompt & optional `model: { providerID, modelID }` and parse `parts` / modified file paths

## 2. Hermes Agent Adapter (`HermesAgentServerAdapter`)
- **Upstream**: `NousResearch/hermes-agent` API Server
- **Endpoints**:
  - `GET /health` — Server liveness verification
  - `GET /v1/models` — Model discovery
  - `GET /api/sessions` — Discover persisted agent threads
  - `POST /v1/chat/completions` — Streaming SSE execution (`X-Hermes-Session-Id`)

## 3. AI Provider Adapters (`AiProviderRouter`)
- **Google Gemini**: Firebase AI Logic (`Firebase.ai`) + App Check attestation
- **OpenAI / OpenRouter / LM Studio / Custom OpenAI**: `POST /v1/chat/completions` (SSE) & `GET /v1/models`
- **Anthropic**: `POST /v1/messages` (`anthropic-version: 2023-06-01`, SSE)
- **Ollama**: `POST /api/chat` (NDJSON stream) & `GET /api/tags`
