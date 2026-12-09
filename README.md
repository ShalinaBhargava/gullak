# Kidhar Gaya

Kidhar Gaya is a personal Android ledger for people who can see **how much** they paid in a bank alert but need to remember **what it was for**. Start a UPI payment with a private note, bring in a bank alert, and link them so the amount appears once in your spending.

## Install the demo

Android 8.0 (API 26) or later is required. The APKs are debug-signed for the hackathon demo.

| APK | SMS workflow |
| --- | --- |
| `kidhar-gaya-standard.apk` | Share or paste a transaction SMS. Android SMS access is unnecessary. |
| `kidhar-gaya-sms-capture.apk` | Adds opt-in capture of new supported bank alerts. Android must grant the installed app permission to receive SMS. |

Open the supplied APK on your phone or run `adb install path/to/kidhar-gaya-standard.apk`. The two APKs have separate ledgers.

## Demo walkthrough

1. Open **Import SMS** and tap **Use sample SMS**. The preview shows a ₹428.50 debit. Tap **Review alert** to put it in the review queue.
2. Open **Bank debit**, give it a name and a private note, then tap **Add to ledger**. Overview now shows ₹428.50 spent. Pasting or sharing the same alert again keeps a single entry.
3. Add an expense or income manually to see the monthly totals update. Open any posted entry to edit its name, category, or note.
4. On a phone with a compatible UPI app, tap **Pay with UPI → Scan UPI QR** and point the camera at a payment QR. If the QR is displayed on the same phone, save it or take a screenshot, then use **Choose QR image**. Check the payee, verify or enter the amount, and add your private note. **Enter UPI ID** is available from the same menu.
5. Continue to the UPI app and approve the payment there. On return, the entry remains pending. After checking the payment in your UPI app or bank, mark it as paid or link a matching SMS debit in the review queue.
6. In the SMS capture APK, open **Settings → Enable auto-capture** and grant access. Settings displays whether capture is on or awaiting permission. New supported alerts enter **Activity → Review**. Share or paste older alerts.

The [demo QR](docs/demo-upi-qr.png) fills ₹261.80 and a synthetic payee so you can check the payment preview. Close the preview after checking it.

## Build and verify

Use Android Studio or the Gradle wrapper with JDK 17 or later, Android SDK 37, and Android Build Tools 36.0.0. Set `ANDROID_HOME` to the SDK directory or point Android Studio to your SDK.

```sh
./gradlew testStandardDebugUnitTest testSmsCaptureDebugUnitTest lintStandardDebug lintSmsCaptureDebug :app:assembleStandardDebug :app:assembleSmsCaptureDebug
```

On Windows, use `gradlew.bat`. APKs are written to `app/build/outputs/apk`. The test suite uses synthetic debit, credit, failed, OTP, balance, and duplicate examples. See the [Codex Evidence Pack](EVIDENCE.md) for verification and the submission rubric.

## How it works

```mermaid
flowchart LR
    A[Bank SMS] --> B[On-device parser]
    B --> C[Review queue]
    D[Pay form with private note] --> E[Pending entry in SQLite]
    D --> F[Android UPI app handoff]
    C --> G[User reviews or links]
    E --> G
    G --> H[Posted ledger and monthly totals]
```

- **Payments.** Camera scans and selected QR images are decoded on-device. Any issuer can encode the standard UPI payment link with a payee and optional amount. Signed UPI QR data is passed through unchanged, and the private note stays local. BharatQR card codes use a separate format. A registered UPI Number can be looked up in a supporting payment app. [NPCI UPI QR guidelines](https://www.npci.org.in/uploads/BHIM_UPI_Guidelines_2026_012a0b1bce.pdf#page=62) · [Google Pay for India Android integration](https://developers.google.com/pay/india/api/android/in-app-payments)
- **SMS.** The optional receiver filters for Indian sender handles before parsing alerts. The parser extracts the INR amount, the direction for your account, and a reference when present. Unrecognized pasted texts show a reason and a manual-entry option. The saved timestamp is the import or arrival time. Duplicate detection uses amount, direction, and reference or a hash for messages without a reference. Suggested links require the same amount and a UPI entry started within the previous 48 hours. The user chooses the actual match. [Google Play SMS permission policy](https://support.google.com/googleplay/android-developer/answer/10208820)
- **Local data.** SQLite stores your ledger. Both APKs omit internet access and disable Android backup for app data. Raw SMS bodies are discarded after parsing. Uninstalling the app removes its local ledger.
