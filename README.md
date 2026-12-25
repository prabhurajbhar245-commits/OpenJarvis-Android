# OpenJarvis Android (v1.1 — Voice Enabled)

Android mobile client APK wrapping the official [`open-jarvis/OpenJarvis`](https://github.com/open-jarvis/OpenJarvis) React frontend with Capacitor and native Android voice support.

## Direct Download

**[Download OpenJarvis.apk (7.5 MB)](https://github.com/prabhurajbhar245-commits/OpenJarvis-Android/raw/main/OpenJarvis.apk)**

- **Version:** `1.1` (`versionCode 2`)
- **Package ID:** `com.openjarvis.mobile`
- **Compatibility:** Android 7.0+ (`minSdkVersion 24`, `targetSdkVersion 36`)
- **SHA-256:** `f97dfdaff382e2abfb90ddeee31578eed5d727f3ba33dc4e5053d1a05ecf74eb`

## Features

- **Voice Input (Native Android `SpeechRecognizer`):** Tap the mic button and speak in Hindi / English / Hinglish (uses phone's default language). Automatically submits your message when you finish speaking.
- **Voice Output (Native Android `TextToSpeech`):** Replies are spoken aloud automatically on your phone speaker (enabled by default; toggleable in Settings). Uses your PC server's STT/TTS backend automatically if configured, and falls back to native Android voice otherwise.
- **LAN HTTP Support:** `usesCleartextTraffic="true"` enabled so you can connect directly to a local Wi-Fi OpenJarvis backend (`http://192.168.x.x:8000`).
- **Mobile Keyboard Support:** `adjustResize` + `viewport-fit=cover`.

## How to Use

1. Download and install **`OpenJarvis.apk`** on your Android phone (allow **Install unknown apps** when prompted).
2. Start the OpenJarvis backend on your PC / laptop / server with CORS enabled for the app:
   ```bash
   OPENJARVIS_CORS_ORIGINS=http://localhost,https://localhost jarvis serve --host 0.0.0.0 --port 8000
   ```
3. Open **OpenJarvis** on your phone → tap **Change URL** (or open **Settings**).
4. Set **API URL** to your PC/server URL (e.g. `http://192.168.1.50:8000`) and enter **API key** if `OPENJARVIS_API_KEY` is configured.
5. Pick a model, tap the **Mic** button, and speak!
