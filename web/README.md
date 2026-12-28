# Talk Stranges — Web Version (`/web`)

This folder contains the standalone **Talk Stranges** Web application wired to the **exact same Firebase project, named Firestore database, and zero-trust security rules** as the Android app so Web and Android users can match and chat 1-on-1 in real time.

## Shared Firebase Backend
- **Project ID:** `gen-lang-client-0333220624`
- **Named Firestore Database ID:** `ai-studio-android-twostran-c525a5de-3cdb-48f9-b714-a901ab10284d`
- **Collections:** `/users`, `/matchmaking`, `/rooms`, `/rooms/{roomId}/messages`, `/reconnect_requests`, `/reports`

## Quick Start
1. Serve the `/web` folder on any local or static web host (Google Sign-In requires `http://localhost` or an `https://` domain authorized in Firebase Console -> Authentication -> Settings -> Authorized domains):
   ```bash
   npx serve web -l 3000
   # or:
   python3 -m http.server -d web 3000
   ```
2. Open `http://localhost:3000` in your browser.
3. Click **Connect API** in the top bar and select `app/google-services.json` from this project (1-click auto-fill) or paste your Firebase Web API Key.
4. Choose your **Region**, **Language (বাংলা / EN)**, and **Conversation Vibe**, then click **Start Chatting**!

## Live Web Link via GitHub Pages
This repository includes `.github/workflows/deploy-web.yml` to host `/web` automatically:
1. In your GitHub repository, open **Settings → Pages** and set **Source** to **GitHub Actions**.
2. Your live Web URL will be published at `https://<your-github-username>.github.io/<your-repo-name>/`.
3. In [Firebase Console → Authentication → Settings → Authorized domains](https://console.firebase.google.com/project/gen-lang-client-0333220624/authentication/settings), add `<your-github-username>.github.io` so Google Sign-In works on your live web link.
