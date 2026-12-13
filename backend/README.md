# AhxanAI Lab — Backend, Firebase, PayZapi & API Documentation

## 1. Architecture Overview
- **Native Android App (`/app`)**: Kotlin + Jetpack Compose (Material 3 Liquid Glass UI), Google Sign-In via Jetpack Credential Manager, Firebase Auth, Cloud Firestore (Enterprise named DB), Firebase AI Logic (`Firebase.ai` + App Check), Android `SpeechRecognizer` & `TextToSpeech`, and DataStore preferences.
- **Backend Server (`/backend`)**: Node.js + TypeScript + Express + Firebase Admin SDK. Handles:
  - Developer API Gateway (`/api/v1/chat/completions`, `/api/v1/images/generations`, `/api/v1/audio/speech`, `/api/v1/audio/transcriptions`)
  - SHA-256 API key verification, per-key RPM rate limiting, monthly quota & credit enforcement
  - PayZapi payment creation & direct `/check` verification (strictly **no webhooks**)
  - Monthly credit reset & server-verified Admin endpoints

---

## 2. Firebase & Google Sign-In Setup
1. **Firebase Project**: `gen-lang-client-0434181849` (database ID in `app/src/main/res/values/firebase_applet_config.xml`).
2. **Android Package & Fingerprints**:
   - `applicationId`: `com.aistudio.ahxanailab.qxtrm`
   - Debug SHA-1 & SHA-256 are pre-registered in `app/google-services.json`. For release builds, add your Play/Upload keystore SHA-1 and SHA-256 in **Firebase Console → Project Settings → Your Apps**.
3. **Optional Email/Password Auth**:
   - Google Sign-In (`GetSignInWithGoogleOption`) is pre-provisioned and active. To also accept Email/Password in Firebase Console, enable **Email/Password** under **Authentication → Sign-in method**.
4. **Optional Firebase Cloud Messaging (FCM)**:
   - In-app notifications are synced in real time via Firestore (`/users/{uid}/notifications`). To enable background OS push delivery, enable Cloud Messaging in Firebase Console and add `firebase-messaging` + a `FirebaseMessagingService`.
5. **App Check**:
   - Debug builds pass `FIREBASE_APPCHECK_DEBUG_TOKEN` via Intent extra. Release builds use `recaptcha_site_key` from `firebase_applet_config.xml`.

---

## 3. Hosting Architecture (InfinityFree vs. Node.js Backend)
- **Why `/backend` cannot run on InfinityFree (`https://ahxanai.xo.je`)**:
  1. The backend uses **Node.js + TypeScript + Express + `firebase-admin`** (`gRPC` + Google Service Account verification + atomic Firestore transactions on your named Enterprise database), whereas InfinityFree only supports PHP/MySQL.
  2. InfinityFree free subdomains (`*.xo.je`) also enforce a browser-only JavaScript/AES cookie challenge (`__test`) that blocks direct JSON API calls from native Android `OkHttpClient`.
  3. Keep `https://ahxanai.xo.je` strictly for your web presence/landing pages (`CORS_ORIGIN` already permits it), and host `/backend` separately over HTTPS on a Node.js-compatible host.

### Option A — Deploy to Google Cloud Run (Recommended, same GCP project)
```bash
cd backend
gcloud run deploy ahxanai-lab-backend \
  --source . \
  --project gen-lang-client-0434181849 \
  --region asia-southeast1 \
  --allow-unauthenticated \
  --set-env-vars "FIREBASE_PROJECT_ID=gen-lang-client-0434181849,FIRESTORE_DATABASE_ID=ai-studio-android-ahxanail-34126569-31c8-4496-94ef-4750db00d8ad,CORS_ORIGIN=https://ahxanai.xo.je,BOOTSTRAP_ADMIN_EMAIL=ahxantalib@gmail.com,PAYZAPI_BASE_URL=https://payzapi.in/api/v1" \
  --set-secrets "PAYZAPI_API_KEY=PAYZAPI_API_KEY:latest,GEMINI_API_KEY=GEMINI_API_KEY:latest"
```

### Option B — Deploy to Render / Railway / Fly.io
- `backend/render.yaml` and `backend/Dockerfile` are included.
- Set `PAYZAPI_API_KEY`, `GEMINI_API_KEY`, and `FIREBASE_SERVICE_ACCOUNT_JSON` (paste your Firebase service account JSON or base64) in the host's Environment/Secrets dashboard.
- Once deployed, verify `GET https://<your-backend-host>/health` returns `{"ok":true,...}`, then paste `https://<your-backend-host>` into `AHXAN_BACKEND_URL` (AI Studio Secrets panel) or inside the Android app under **Profile → Backend Server Endpoint**.

### Local Emulator Development
```bash
cd backend
cp .env.example .env
npm install
npm run build
npm start
```
For Android Emulator local testing, `AHXAN_BACKEND_URL` defaults to `http://10.0.2.2:8787`.

---

## 4. PayZapi Setup (No Webhooks)
1. Obtain your API key from PayZapi (`https://payzapi.in`) and set `PAYZAPI_API_KEY` in `backend/.env` (**never** in the Android APK).
2. Supported providers: `fampay` (default), `paytm`, `bharatpe`, `binance`.
3. Flow:
   - App calls `POST /api/payments/create` -> backend creates internal order + PayZapi `/create` order -> returns `checkoutUrl`.
   - User pays on PayZapi hosted checkout (`GET /pay/{order_id}`).
   - User taps **Check Payment Status** in app -> backend calls PayZapi `GET /check?order_id={order_id}`, verifies `order_id` and `amount`, prevents duplicate activation inside a Firestore transaction, and activates the subscription.

---

## 5. AhxanAI Developer API Documentation
Base URL: `https://YOUR_BACKEND_HOST`
Header: `Authorization: Bearer YOUR_AHXANAI_API_KEY`

### Endpoints
- `POST /api/v1/chat/completions` — `{ "model": "gemini-4-hydrogen", "messages": [{"role": "user", "content": "Hello"}] }`
- `POST /api/v1/images/generations` — `{ "model": "gemini-nano-banana-2.1", "prompt": "Neon liquid glass orb" }`
- `POST /api/v1/audio/speech` — `{ "model": "gemini-3.1-flash-tts-preview", "input": "Welcome to AhxanAI Lab" }`
- `POST /api/v1/audio/transcriptions` — `{ "model": "gemini-4-hydrogen", "audio_base64": "...", "mime_type": "audio/mp3" }`

---

## 6. Admin Setup Instructions
- The runtime account (`ahxantalib@gmail.com`, verified email) has bootstrap Admin access in `firestore.rules` and the backend.
- To grant admin privileges to additional users securely, create a document `/admins/{uid}` in Firestore Console (or via Firebase Admin SDK) with `{ "role": "admin" }`.
- In the Android app, admins see the **Admin Console** button on the Home & Profile screens for User, AI Model/Tool, API Key, Subscription Plan, PayZapi Order, App Banner/Maintenance, and Audit Log management.
