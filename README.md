# GrowHaz Verify & Mobile Armor (Native Android)

Native **Kotlin + Jetpack Compose** Android app combining:
1. **Database-First Document Verification** — On-device SHA-256 `file_hash`, `content_hash`, ordered per-word `word_hashes`, domain-separated `merkle_root`, word-diff inspection, **ML Kit offline OCR (English + Hindi Devanagari)**, **Self-Hosted OCR endpoint connector**, live **QR scanner**, and optional Arbitrum One blockchain anchoring.
2. **GrowHaz Mobile Armor** — Play-Store-safe device security suite:
   - **Live Outgoing Data Monitor & Domain Blocker (`VpnService` DNS-only tunnel):** Shows every domain apps on your phone contact in real time, blocks known phishing/malware/punycode/tracker domains automatically, and supports 1-tap custom block/allow rules without slowing down regular internet traffic.
   - **Link & Download Threat Checker:** Inspects suspicious links, safely unshortens redirect chains without downloading payloads, catches Indian banking/UPI impersonation and direct `.apk`/`.exe` downloads, and integrates directly with the Android **Share Sheet** (WhatsApp, SMS, Chrome → Share → GrowHaz Verify).
   - **Installed App Risk Scanner (`PackageManager`):** Detects sideloaded APKs and high-risk permission combinations (SMS/OTP reading, Screen Overlay, Install APKs, Call Logs) with 1-tap App Info and Uninstall shortcuts.

## Download & Install APK
Download the latest compiled debug APK from the **[Releases](https://github.com/outstandingom/growhaz-android-verify/releases)** tab (or directly from the **Actions** build artifacts), transfer to your Android phone, and install.

## Local Build
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat assembleDebug --no-daemon
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`.
