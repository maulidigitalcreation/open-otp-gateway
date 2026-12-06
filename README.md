# Open OTP Gateway (Zero-Cost Reverse-OTP Verification System)

> **$0 Phone Verification** using an Android phone as a Reverse-OTP relay — **No DLT Registration, No Twilio, No Firebase Blaze, No Per-SMS Fees.**

Built by **[Mauli Digital / MahaForms](https://mahaforms.in)** and released as open-source under the **MIT License** so any developer, startup, or local portal worldwide can verify phone numbers for free.

---

## Why Reverse-OTP?

Traditional SMS OTP APIs worldwide require expensive per-SMS fees, strict carrier/compliance approvals, or cloud lock-in.

With **Reverse-OTP**:
1. Your website generates a short one-time code (e.g., `VERIFY OTP-849210`) and shows **two QR codes / 1-tap links**:
   - **SMS** (`SMSTO:+15550100000:VERIFY OTP-849210`)
   - **WhatsApp Fallback** (`https://wa.me/15550100000?text=VERIFY%20OTP-849210`)
2. The user scans with Google Lens (or taps the button on mobile) and sends the message from their own SIM / WhatsApp.
3. Your dedicated Android device running **Open OTP Gateway** reads the incoming message and sends a secure `POST` webhook to **any backend you choose** (Cloudflare Worker, Node.js, Python, PHP, Firebase, etc.).
4. Your backend verifies that the **sender's phone number matches the registered number** and marks the user as **✓ Verified** in real time!

---

## Architecture

```text
┌─────────────────────────────────────────────────────────────────────────┐
│  1. Website / App                                                       │
│     User clicks "Verify" -> POST /v1/otp/start -> Gets OTP-849210       │
│     Shows Dual QR: [SMS QR (Google Lens)] + [WhatsApp QR / Button]      │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │ User sends "VERIFY OTP-849210"
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  2. Android Gateway Phone (Open OTP Gateway App — Read-Only, 24/7)      │
│     • SmsVerificationReceiver (SMS_RECEIVED)                            │
│     • OtpNotificationListenerService (WhatsApp, WA Business, Telegram)  │
│     • GatewayKeepAliveService (Foreground + Boot Auto-Start)            │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │ HTTP POST + Authorization: Bearer <SECRET>
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  3. Your Backend (Cloudflare Worker / Node.js / Python / PHP / Any)     │
│     • Verifies Bearer Secret Token                                      │
│     • Checks code (10-min TTL) & matches senderNumber == mobileNumber   │
│     • Marks user as VERIFIED -> Website polling sees ✓ Verified!        │
└─────────────────────────────────────────────────────────────────────────┘
```

---

## Key Features

- **100% Backend-Agnostic** — Works with **Cloudflare Workers**, **Node.js**, **Python**, **PHP**, **Firebase**, or any HTTP server. Cloudflare is **not** required.
- **Zero Hardcoded Secrets or URLs** — Configure your **Server API Link** and **Secret Key** directly inside the Android app's **Settings** tab (stored locally on-device with `allowBackup="false"`).
- **SMS + WhatsApp + Telegram Support** — If a user has no SMS balance, they can verify via WhatsApp in 1 tap.
- **100% Firebase-Free & Telemetry-Free** — No `google-services.json`, no analytics, no auto-reply spam.
- **24/7 Anti-Battery-Saver Guard** — Includes `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, Foreground `dataSync` service, and `BOOT_COMPLETED` auto-restart.

---

## Included Backend & Frontend Examples (`backend-examples/`)

You can run the complete system in 10 minutes using the included reference code:

- [`backend-examples/cloudflare-worker.ts`](backend-examples/cloudflare-worker.ts) — Ready-to-deploy Cloudflare Worker + D1 SQLite backend (`/v1/otp/start`, `/v1/otp/verify`, `/v1/otp/status`).
- [`backend-examples/nodejs-express.js`](backend-examples/nodejs-express.js) — Minimal Node.js + Express backend (no Cloudflare needed).
- [`backend-examples/website-qr-widget.tsx`](backend-examples/website-qr-widget.tsx) — React Dual-QR (SMS + WhatsApp) verification widget with 3-second polling.

---

## Android Webhook API Contract

### Request Headers

```http
Content-Type: application/json; charset=UTF-8
Accept: application/json
Authorization: Bearer <your-secret-key>
User-Agent: OtpGateway-Android/1.0
```

### JSON Body

```json
{
  "sender": "+15550100000",
  "senderNumber": "+15550100000",
  "code": "OTP-849210",
  "message": "VERIFY OTP-849210",
  "channel": "WHATSAPP",
  "timestamp": 1735689600000
}
```

| Field | Description |
| --- | --- |
| `sender` / `senderNumber` | Extracted phone number or sender identifier |
| `code` | Matched verification code (e.g. `OTP-849210`) |
| `message` | Raw incoming message text |
| `channel` | `SMS_RECEIVER`, `SMS_NOTIFICATION`, `WHATSAPP`, `WHATSAPP_BUSINESS`, `TELEGRAM`, or `MANUAL_TEST` |
| `timestamp` | Unix timestamp in milliseconds |

---

## Quick Setup & Pre-Flight Checklist (Android Device)

> **Recommended Hardware:** Use a **dedicated spare Android phone** kept plugged in on Wi-Fi/mobile data with an active SIM card for your gateway number.

1. **Install the App:**
   - Download the APK from **GitHub Releases** (if published) **or** open this repo in Android Studio and build via `./gradlew assembleDebug`.
2. **Configure API Settings (`Settings` Tab):**
   - Enter your **Server API Link** (always use `https://` in production).
   - Enter your **Secret Key (Bearer Token)** — must match `BOT_WEBHOOK_SECRET` on your server.
   - Tap **Save** and **Test API Link**.
3. **Grant All Required Permissions (`Settings` Tab Live Status Check):**
   - **Notification Listener** — Required for WhatsApp, WA Business, Telegram, and SMS notifications.
   - **SMS Reader (`RECEIVE_SMS` & `READ_SMS`)** — Reads incoming SMS directly in the background (more reliable than notifications alone).
   - **Unrestricted Battery (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)** — Exempts the app from Android Doze/Battery Saver. On Xiaomi/Oppo/Vivo/Samsung devices, also enable **AutoStart / Lock in Recents**.
   - **24/7 Keep-Alive Service (`GatewayKeepAliveService`)** — Runs a persistent foreground `dataSync` notification and auto-restarts on `BOOT_COMPLETED`.

---

## Reliability, Limitations & Security

- **Notification Listener Caveats (WhatsApp / Telegram):**
  - Android Notification Listener can occasionally miss messages if notifications are manually dismissed, bundled by the OS, or killed by aggressive OEM battery savers.
  - **Best Practice:** Always keep the **SMS channel** enabled as primary (`SMS_RECEIVED` BroadcastReceiver) and WhatsApp as fallback, and verify the green permission indicators in the app's **Settings** tab.
- **Webhook Retry Behavior:**
  - `OtpVerificationProcessor` performs an immediate `POST` and automatically **retries once (`postWithSingleRetry`)** on transient network or server failures.
  - Failed deliveries are recorded in the in-app **Logs** tab (there is no persistent disk offline queue yet; if a backend is down for an extended period, users can click **Regenerate QR** on your website).
- **Replay, TTL & Rate-Limiting (Backend Responsibility):**
  - Always enforce a strict **TTL** (e.g., 10 minutes), **single-use** status check (reject codes already marked `VERIFIED` — see `backend-examples/`), **sender number matching**, and **rate-limiting** (e.g., max 1 initial + 2 QR regenerations per number) on `/v1/otp/start`.
- **Transport Security:**
  - Always use **`https://`** in production and never hardcode secrets or commit `.env` / `.jks` keystore files.

---

## License

MIT License — Copyright (c) 2026 **Mauli Digital (MahaForms)**. Free for personal and commercial use.
