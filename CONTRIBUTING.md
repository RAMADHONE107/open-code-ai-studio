# Contributing to Open Code Studio

Thank you for contributing to **Open Code Studio**!

## Development Standards
1. Follow Kotlin + Jetpack Compose Material 3 conventions and MVVM architecture.
2. Keep all external agent adapters isolated under `com.example.agents` implementing `ExternalAgentAdapter`.
3. Never hardcode API keys or persist secrets in plaintext or Firestore. Use `EncryptedSecretVault`.
4. Keep `firestore.rules`, `firebase-blueprint.json`, and `firestore.test.js` synchronized whenever modifying workspace entities.
5. Verify builds before opening a PR:
   - `gradle :app:compileDebugKotlin`
   - `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js`
