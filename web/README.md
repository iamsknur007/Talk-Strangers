# Talk Stranges — Zero-Signup Web & Android Architecture (`/web`)

This folder contains the standalone **Talk Stranges** Web application built with **zero signup, zero API keys, end-to-end AES-256-GCM live room encryption, and encrypted browser storage**:

- **No Signup / No API Keys Needed:** Visitors open the web link and click **Start Chatting** immediately—no login wall, no Google account, and no GitHub repository secrets required.
- **Cross-Platform Live Matching (Web ↔ Android):** Uses the exact same MQTT v3.1.1 over WSS relay protocol and NIST AES-256-GCM room encryption as the Android app so Web and Android users match 1-on-1 in real time.
- **Secure Web Storage (`SecureWebVault`):** Saved chat sessions and messages are encrypted on-device using a **non-extractable 256-bit AES-GCM Web Crypto key (`crypto.subtle`)** and persisted inside **IndexedDB** (`talk_stranges_secure_vault_v1`).
- **Phone Secure SQL Storage (Android):** On Android, messages are encrypted with an **Android Keystore (`AndroidKeyStore`) 256-bit AES-GCM key** and persisted locally in **Room SQLite (`talk_stranges_secure_vault.db`)**.

## Quick Start / Hosting
- **GitHub Pages:** Push to GitHub — works out of the box with both **GitHub Actions** (`.github/workflows/deploy-web.yml`) and **Deploy from a branch** (`/index.html` redirect) with zero secrets required.
- **Local Preview:**
  ```bash
  npx serve web -l 3000
  ```
