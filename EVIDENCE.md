# Codex Evidence Pack

Gullak is a personal Android ledger for annotated UPI payments and bank transaction SMS. Earlier builds used the name Kidhar Gaya.

## Stages and model use

Model: Codex. This session identifies the model as `gpt-5.6-luna`. Earlier build sessions recorded the GPT-6 family without an exact variant or reasoning-effort value. One Codex agent handled all recorded stages.

| Stage | Codex capability used | Why it fit | Evidence |
| --- | --- | --- | --- |
| Discovery | Workspace inspection and primary-source web research | Android permission and UPI provider restrictions affect what can run on a judge's device. | Google Play and Google Pay citations in the README |
| Design | Architecture and edge-case reasoning | Payments, pending records, and untrusted alerts need different state transitions to avoid premature totals or duplicate entries. | `README.md`, `Ledger.java`, `AGENTS.md` |
| Build | Source editing and Android CLI | One native project provides a standard APK and an opt-in SMS APK. SQLite keeps transaction data and notes local. | Gradle configuration and variant manifests under `app/` |
| Verification | JVM tests, APK inspection, and Android emulator | Parser behavior, package permissions, and real Android navigation need different test surfaces. | Verification results below |
| Handoff | Runnable APKs and a judge walkthrough | Judges can try expense review without a bank account or real SMS. | `README.md` and the APKs |

## Build with Codex lifecycle

| Required stage | What happened | Evidence |
| --- | --- | --- |
| Understand | Defined the problem as attaching a private reason to a real bank debit while preserving privacy and avoiding duplicate spending totals. | Product description and discovery notes in this file |
| Plan | Chose separate pending, SMS review, and posted states, two Android flavors, integer paise, local classification, and explicit confirmation. | `AGENTS.md`, `Ledger.java`, `README.md` |
| Build | Implemented SMS parsing and history import, local categorization, loan comparison, QR decoding, UPI handoff, source-message retention, and the Gullak UI. | Git commit history and `app/` |
| Test | Ran both flavor test suites, both lint tasks, APK inspection, synthetic Android instrumentation, QR round trips, and migration checks. | Verification sections below |
| Review | Investigated the provider amount prompt and security decline, preserved signed QR payloads, and moved static QR amount entry to the provider scanner. | UPI amount and security decline section |
| Document | Wrote setup instructions, the demo walkthrough, architecture notes, privacy boundaries, and this evidence pack. | `README.md`, `AGENTS.md`, `EVIDENCE.md` |
| Ship | Built two runnable APK releases, installed Gullak on the Pixel, and prepared the public repository submission. | `release/`, installation evidence below |
| Automate | Added a GitHub Actions workflow that runs tests, lint, and both APK builds on every push and pull request. | `.github/workflows/android.yml` |

Significant design choice: SMS extracts candidate transaction details. UPI approval stays in the provider app, and the ledger requires user confirmation. A ₹428.50 synthetic debit with a ₹19,280 balance demonstrates why parsing the first plausible number without reviewing context can distort spending totals.

## Verification

- **Build and lint.** Gradle assembled both APKs and completed both lint tasks with zero errors. Lint prompted an API 27 navigation style, removal of an unnecessary in-app broadcast, and declaration that telephony is optional. The capture switch is shown on devices with telephony support.
- **Unit tests.** Ten tests passed in each APK flavor. They cover integer paise, Indian number grouping, credit-card debit wording, income, available balances, OTPs, failed and ambiguous messages, sender filtering, and duplicate references.
- **APK inspection.** Android signature verification passed on both APKs. Both QR-enabled packages declare `CAMERA`. The capture package also declares `RECEIVE_SMS`. Both packages omit internet access.
- **SMS import on Android.** Both APKs installed on a Pixel 9 emulator. The standard app showed a ₹428.50 draft from a synthetic SMS, counted it after review, rejected the same alert shared again, and retained the total after a restart. [SMS review screenshot](docs/sms-review.png) · [Overview screenshot](docs/overview.png)
- **Payment handoff correction.** An Android package lookup failed to see the test handler. The app now launches Android's UPI intent directly and removes the pending entry if the system reports no handler. [Android package visibility guide](https://developer.android.com/training/package-visibility/use-cases)
- **Physical device launch.** ADB installed the SMS capture APK on a physical Pixel 9. Android reported a successful cold launch, and the app process was running afterward.
- **Device checks still open.** Delivery of a new SMS through the background receiver and the corrected UPI handoff still need end-to-end device verification. Live payment acceptance depends on the UPI provider and payee.

See the README for the build commands and demo walkthrough.

## Follow-up after the first phone run

- A read-only ADB check showed that Android had granted SMS access while the app's capture switch was off. Version 0.2.0 displays the capture state and records the user's choice before requesting Android permission. Capture applies to new alerts. Pasting a message displays a preview or a reason it needs manual entry.
- The reported ICICI format describes a debit to the user's account and a credit to the recipient. The old parser discarded it. A sanitized fixture now verifies the ₹261.80 debit and a synthetic reference introduced by `UPI:`. The sender filter accepts transactional and service suffixes.
- The new UPI QR path uses an offline scanner. QR tests cover fixed and user-entered amounts, signed payloads, and invalid codes. The 17-test suite passed in each build flavor, along with both Gradle lint tasks.
- Version 0.2.0 installed over the existing Pixel 9 app. On the phone, sharing the synthetic ICICI fixture displayed a ₹261.80 debit preview. The demo QR image also decoded back to its original synthetic UPI payload.
- The first scanner launch on the Pixel exposed a missing `ContextCompat` runtime class. Version 0.2.1 declares AndroidX Core directly for the scanner's camera permission flow. After updating, ADB navigation from **Pay with UPI → Scan UPI QR** opened the scanner activity on the Pixel. A camera scan of a physical QR, a newly delivered bank SMS, and a live UPI payment remain to be checked.
- Version 0.2.2 accepts additional UPI link formatting and adds on-device decoding of a selected QR image. Tests cover different UPI handles, conflicting amounts, and light and dark screenshot fixtures. Both APKs passed 19 unit tests and lint. The update installed on the Pixel, and the lock screen prevented verification of the image picker. The exact PhonePe and Federal Bank codes reported by the tester were unavailable.

## SMS history and spending insights

- Version 0.3.0 uses a separate, user-initiated inbox permission in the SMS capture build. The Android query is bounded to the rolling three-month window ending at the start of today. Imported rows use received timestamps and save derived ledger fields. The standard APK has no SMS permissions.
- A bundled multinomial Naïve Bayes model learns word and phrase likelihoods from curated synthetic examples. It classifies locally, defaults to `Other` for unfamiliar or ambiguous expenses, and leaves edited categories in place. Plain expenses post directly, while a possible match to an existing UPI entry requires the user's decision.
- The loan comparison calculates monthly interest in paise. Its optional history-based suggestion uses one quarter of the smallest recorded surplus from at least two completed months after the user confirms that regular bills and payments are included. The fixed-rate comparison uses the loan terms entered by the user. [RBI prepayment directions](https://www.rbi.org.in/scripts/NotificationUser.aspx?Id=12878)
- The Gradle wrapper built both APKs with 24 passing tests in each flavor and completed both lint tasks. The added tests exercise an India-local import boundary, category confidence and derived merchant labels, partial month exclusion, and loan amortization. Both APK signatures verified.
- A separate synthetic instrumentation app on the Pixel 9 passed checks for the v1 SQLite migration, historical-date totals, repeated imports, preserved category edits, dismissal deduplication, and explicit UPI matching. The production SMS capture APK installed and launched as 0.3.0. Android showed the new inbox permission awaiting the user's grant, so the device check used synthetic records only.

## Transaction source messages

- Version 0.3.1 keeps the original bank SMS in the private ledger database and opens it from **View source SMS**. A database migration adds an optional message field. Re-imports fill missing attachments on existing entries and linked UPI payments without creating extra transactions. Explicit UPI linking moves the attachment with the reference, and dismissing an entry clears its stored message.
- Both APKs built and passed 25 unit tests per flavor and Android lint. A synthetic message fixture verified that parsing preserves its line breaks, whitespace, and bank footer for display. Both APK signatures verified, and the SMS permissions remain limited to the SMS capture flavor.
- An isolated Android instrumentation run with synthetic records passed v1 and v2 ledger upgrades, backfill for existing SMS and UPI entries, preservation of edited categories and private notes, exact message retention, clearing dismissed attachments, and transfer of the message during explicit UPI linking.

## Gullak rename

Version 0.3.2 adopts the name Gullak and updates the demo QR. The Gradle wrapper completed both test suites, both lint tasks, and both APK builds. APK inspection confirmed the Gullak launcher label, and verified that each variant kept its package ID and signing certificate for in-place updates. The demo QR decoded to the expected synthetic payment payload.

The Pixel 9 accepted the in-place update. ADB verified that the installed APK's SHA-256 hash matched the build labeled Gullak.

## UPI amount and security decline

- A tester reported being asked for the amount again after scanning a QR, then showed a security decline from the payment app at **Proceed to Pay**. The screenshot did not identify the exact provider rule or the QR payload. The previous Gullak form asked for an amount even when it had to preserve a signed QR whose payload omitted that field. [NPCI UPI linking specification](https://www.labnol.org/files/linking.pdf#page=5) · [PhonePe UPI terms](https://www.phonepe.com/terms-conditions/upi/app/)
- Version 0.3.3 saves an image with the original QR payload so the user can select it in the provider's own scanner. Users enter the amount there when the QR omits it. The optional payment-link path sends the amount and currency for unsigned codes and preserves signed codes byte for byte. The note stays local. Users explicitly confirm payment or link a bank alert before the pending entry is posted.
- Codex used source inspection, primary-source research, the Gradle wrapper, and ADB. Both APKs passed 28 unit tests per flavor and both lint tasks. Regression tests cover exact signed data, formatting of unsigned links, explicit decline responses, and QR round-tripping with Unicode. APK inspection confirmed the launcher name, stable package IDs and signing certificate, and SMS permissions limited to the capture build.
- A separate Pixel 9 test app with synthetic data passed ledger upgrades from versions 1–3, pending payments with an unknown amount, explicit SMS linking with the note and bank message retained, and exact recovery of the QR payload from the saved Android gallery image. The 0.3.3 SMS capture build installed in place and launched. The installed APK hash matched the release file. No live payment was attempted.

## User-confirmed live device results

- On 23-Dec-2026, the user confirmed that a real UPI payment works through the provider flow and that new bank SMS alerts are arriving on the phone. These results complete the previously open real-world checks, while the provider remains responsible for payment authorization and Android remains responsible for SMS delivery.

## Judging coverage

| Criterion | Points | Evidence |
| --- | ---: | --- |
| Lifecycle Coverage and Depth | 30 | Discovery, design, implementation, verification, and handoff above. |
| Codex Capability Use and Fit | 25 | Sources establish platform constraints. Code changes and CLI checks exercise different failure modes. |
| Model and Reasoning-Effort Discipline | 20 | Known model family is recorded. Exact variant and effort remain unverified. |
| Working Result and Engineering Craft | 15 | Runnable APKs, paise arithmetic, duplicate prevention, review state, and local storage. |
| Problem Worth Solving and Originality | 10 | A private note added before paying can be linked to a later bank alert without counting the transaction twice. |

## Submission deliverables

- Public GitHub repository with commit history, `AGENTS.md`, tests, GitHub Actions, and the [Gullak 0.3.3 release](https://github.com/ShalinaBhargava/gullak/releases/tag/v0.3.3).
- Full Codex thread ledger with observed timestamps, durations, model, reasoning effort, capability types, assistant responses, redaction notes, and token-availability limits is in [`CODEX_EVIDENCE_PACK.md`](CODEX_EVIDENCE_PACK.md).

## Public repository privacy audit

- 24-Dec-2026 audit checked tracked source, documentation, tests, screenshots, Git history, and public GitHub security metadata for credentials, private keys, API tokens, ledger databases, raw SMS, UPI identifiers, phone numbers, and local attachment paths.
- No credential-shaped matches were found. GitHub reports secret scanning enabled and push protection enabled. A local `gitleaks` executable was unavailable, so the audit used Git history inspection, tracked-file pattern scans, and GitHub's available security metadata.
- Account-like values in `BankAlertTest.java`, `UpiQrTest.java`, the demo QR, and screenshots are synthetic fixtures documented for testing. The repository contains no ledger database or user inbox export. Release APKs are kept in the GitHub release and are built from source, while the local `release/` directory is ignored by Git.
- The Codex transcript pack had historical local file paths in assistant messages. Those paths were replaced with redacted labels before this audit commit. The public pack does not include the user's bank alert wording, UPI identifier, authentication code, or screenshot filename path.
- Codex Evidence Pack. This file records the build stages and verification.
- Runnable Android APKs. Follow the demo walkthrough in the README.
