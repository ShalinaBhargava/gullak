# Gullak

Gullak is a personal Android ledger for people who can see **how much** they paid in a bank alert but need to remember **what it was for**. Start a UPI payment with a private note, bring in a bank alert, and link them so the amount appears once in your spending.

## Install the demo

Android 8.0 (API 26) or later is required. The APKs are debug-signed for the hackathon demo.

## Public submission

The source repository is [github.com/ShalinaBhargava/gullak](https://github.com/ShalinaBhargava/gullak). Download the runnable [Gullak 0.3.3 release](https://github.com/ShalinaBhargava/gullak/releases/tag/v0.3.3), which includes both APK variants.

| APK | SMS workflow |
| --- | --- |
| `gullak-standard.apk` | Share or paste a transaction SMS. Android SMS access is unnecessary. |
| `gullak-sms-capture.apk` | Adds opt-in capture of new bank alerts and a three-month inbox import. Android grants delivery and inbox access separately. |

Open the supplied APK on your phone or run `adb install path/to/gullak-standard.apk`. To update an existing installation, use the APK for the same build. The two APKs have separate ledgers.

## Demo walkthrough

1. Open **Import SMS** and tap **Use sample SMS**. The preview shows a ₹428.50 debit. Tap **Add to ledger** to count it.
2. Open a transaction in Activity to edit its name, category, or private note. Tap **View source SMS** to read its original bank message. For alerts imported before version 0.3.1, paste the message again or re-run the history import to attach it to the existing entry.
3. In the SMS capture build, tap **Settings → Import last 3 months**. Confirm the displayed dates and allow inbox access. **Insights** shows monthly spending and a category breakdown.
4. Tap **Pay with UPI → Scan UPI QR**. If the QR is already on your phone, use **Choose QR image**. Check the payee, add your private note, and tap **Save QR for Scan & Pay**.
5. Open your UPI app's scanner and select the saved image from its gallery. If the code has no amount, enter it in the UPI app. After checking the payment in your UPI app or bank, open its bank alert in **Activity** and link it to the pending entry, or open the pending entry and tap **Mark as paid**.
6. In the SMS capture APK, open **Settings → Enable auto-capture** and grant access. Clear new bank alerts count automatically. Use **Activity → Review** to handle possible matches to UPI entries.
7. Open **Insights → Compare loan repayments**. Enter the remaining principal, annual interest rate, and monthly payment. Enter an extra amount to compare or confirm that your recorded expenses include regular loan payments and bills to use the history-based suggestion.

The [demo QR](docs/demo-upi-qr.png) fills ₹261.80 and a synthetic payee so you can check the payment preview. Close the preview after checking it.

## Build and verify

Use Android Studio or the Gradle wrapper with JDK 17 or later, Android SDK 37, and Android Build Tools 36.0.0. Set `ANDROID_HOME` to the SDK directory or point Android Studio to your SDK.

```sh
./gradlew testStandardDebugUnitTest testSmsCaptureDebugUnitTest lintStandardDebug lintSmsCaptureDebug :app:assembleStandardDebug :app:assembleSmsCaptureDebug
```

On Windows, use `gradlew.bat`. APKs are written to `app/build/outputs/apk`. The test suite uses synthetic debit, credit, failed, OTP, balance, and duplicate examples. See the [Codex Evidence Pack](EVIDENCE.md) for verification and the submission rubric.

Every push and pull request runs the same tests, lint checks, and two APK builds through [GitHub Actions](.github/workflows/android.yml).

## How it works

```mermaid
flowchart LR
    A[New SMS or requested inbox import] --> B[On-device parser and category model]
    B --> C[Possible matches for review]
    B --> H[Posted ledger and Insights]
    D[Pay form with private note] --> E[Pending entry in SQLite]
    D --> F[UPI app Scan & Pay or payment link]
    C --> G[User reviews or links]
    E --> G
    G --> H
```

- **Payments.** Gullak decodes QR codes on-device and saves an image with the original UPI payload. Android 10 and later save it to the Gullak album. Earlier versions ask where to save it. **Open payment link** and **Enter UPI ID** are also available for compatible payment flows. Gullak preserves signed data and keeps the private note in its ledger. The UPI provider decides whether to accept a payment. [NPCI UPI linking specification](https://www.labnol.org/files/linking.pdf#page=5) · [Google Pay for India Android integration](https://developers.google.com/pay/india/api/android/in-app-payments)
- **SMS.** The requested import covers the period from three months ago through yesterday in the phone's local time. Imported entries keep their inbox timestamps. Pasted alerts use the time they were added until the importer matches them to a dated inbox entry. A local Naïve Bayes model suggests expense categories from known transaction wording and falls back to **Other**. Amount, direction and a bank reference or message hash prevent duplicate imports. An alert that could match a same-amount UPI entry from the preceding 48 hours stays in Review until the user decides. For a pending QR payment with the amount still blank, the user can open the debit alert in Activity and explicitly link it. [Google Play SMS permission policy](https://support.google.com/googleplay/android-developer/answer/10208820)
- **Insights and loan estimates.** The spending view labels partial months and groups posted expenses by category. The repayment suggestion uses 25% of the lowest recorded surplus across at least two complete months with income and spending, rounded down to whole rupees. The calculator assumes a fixed rate, monthly interest, and extra payments applied to principal. Check the lender's repayment terms and any prepayment charges. [RBI prepayment directions](https://www.rbi.org.in/scripts/NotificationUser.aspx?Id=12878)
- **Local data.** SQLite stores your ledger and the original message for each recognized SMS entry. Linking an alert to a UPI entry moves its source message with it. Both APKs omit internet access and disable Android backup for app data. Uninstalling the app removes its local ledger.
