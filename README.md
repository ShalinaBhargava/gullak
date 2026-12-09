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

1. Open **Import SMS**, tap **Use sample SMS**, then tap **Review alert**. The review queue shows a ₹428.50 debit. The sample's ₹19,280 balance is ignored.
2. Open **Bank debit**, give it a name and a private note, then tap **Add to ledger**. Overview now shows ₹428.50 spent. Pasting or sharing the same alert again keeps a single entry.
3. Add an expense or income manually to see the monthly totals update. Open any posted entry to edit its name, category, or note.
4. On a phone with a compatible UPI app, tap **Pay with UPI** and fill in the payee, UPI ID, amount, and private note. Continue to the UPI app and approve the payment there. On return, the entry remains pending. After checking the payment in your UPI app or bank, mark it as paid or explicitly link the matching debit in the SMS review queue.
5. In the SMS capture APK, open **Settings → Enable auto-capture** and grant access. Supported new alerts enter **Activity → Review**. Use share or paste for older alerts or if the installer or device restricts the permission.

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

- **Payments.** Android opens a UPI provider with the payee, amount, currency, and a generated reference. The app stores the note locally. Success is recorded only after the user confirms it. Live compatibility depends on the UPI provider and payee. Recurring UPI AutoPay requires a separate authorization mandate. [Google Pay for India Android integration](https://developers.google.com/pay/india/api/android/in-app-payments) · [NPCI UPI AutoPay guidelines](https://www.npci.org.in/uploads/BHIM_UPI_Brand_guideline_November_2026_075e44f4af.pdf#page=35)
- **SMS.** The optional receiver accepts supported Indian bank sender handles. The parser extracts INR amount, direction, and reference when present. Alerts with ambiguous amounts, OTPs, and failed or pending payments are skipped. The saved timestamp is the import or arrival time. Duplicate detection uses amount, direction, and reference or a hash for messages without a reference. Suggested links require the same amount and a UPI entry started within the previous 48 hours. The user chooses the actual match. Google Play restricts SMS permissions and requires a declaration for eligible money-management apps. [Google Play SMS permission policy](https://support.google.com/googleplay/android-developer/answer/10208820)
- **Local data.** SQLite stores your ledger. Both APKs omit internet access and disable Android backup for app data. Raw SMS bodies are discarded after parsing. Uninstalling the app removes its local ledger.
