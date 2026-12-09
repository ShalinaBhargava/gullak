# Codex Evidence Pack

Project: Kidhar Gaya, a personal Android ledger for annotated UPI payments and bank transaction SMS.

## Stages and model use

Model: Codex, based on GPT-6. The exact model variant and reasoning-effort setting are not exposed to this run. One Codex agent handled all recorded stages.

| Stage | Codex capability used | Why it fit | Evidence |
| --- | --- | --- | --- |
| Discovery | Workspace inspection and primary-source web research | Android permission and UPI provider restrictions affect what can run on a judge's device. | Google Play and Google Pay citations in the README |
| Design | Architecture and edge-case reasoning | Payments, pending records, and untrusted alerts need different state transitions to avoid premature totals or duplicate entries. | `README.md`, `Ledger.java`, `AGENTS.md` |
| Build | Source editing and Android CLI | One native project provides a standard APK and an opt-in SMS APK. SQLite keeps transaction data and notes local. | Gradle configuration and variant manifests under `app/` |
| Verification | JVM tests, APK inspection, and Android emulator | Parser behavior, package permissions, and real Android navigation need different test surfaces. | Verification results below |
| Handoff | Runnable APKs and a judge walkthrough | Judges can try expense review without a bank account or real SMS. | `README.md` and the APKs |

Significant design choice: SMS extracts candidate transaction details. UPI approval stays in the provider app, and the ledger requires user confirmation. A ₹428.50 synthetic debit with a ₹19,280 balance demonstrates why parsing the first plausible number without reviewing context can distort spending totals.

## Verification

- **Build and lint.** Gradle assembled both APKs and completed both lint tasks with zero errors. Lint prompted an API 27 navigation style, removal of an unnecessary in-app broadcast, and declaration that telephony is optional. The capture switch is shown on devices with telephony support.
- **Unit tests.** Ten tests passed in each APK flavor. They cover integer paise, Indian number grouping, credit-card debit wording, income, available balances, OTPs, failed and ambiguous messages, sender filtering, and duplicate references.
- **APK inspection.** Android signature verification passed on both APKs. The standard package declares zero permissions. The capture package declares `RECEIVE_SMS`. Neither package declares internet access.
- **SMS import on Android.** Both APKs installed on a Pixel 9 emulator. The standard app showed a ₹428.50 draft from a synthetic SMS, counted it after review, rejected the same alert shared again, and retained the total after a restart. [SMS review screenshot](docs/sms-review.png) · [Overview screenshot](docs/overview.png)
- **Payment handoff correction.** An Android package lookup failed to see the test handler. The app now launches Android's UPI intent directly and removes the pending entry if the system reports no handler. [Android package visibility guide](https://developer.android.com/training/package-visibility/use-cases)
- **Device checks still open.** The emulator's package manager stopped responding during the repeat install. Delivery of a new SMS through the background receiver and the corrected UPI handoff still need end-to-end device verification. Live payment acceptance depends on the UPI provider and payee.

See the README for the build commands and demo walkthrough.

## Judging coverage

| Criterion | Points | Evidence |
| --- | ---: | --- |
| Lifecycle Coverage and Depth | 30 | Discovery, design, implementation, verification, and handoff above. |
| Codex Capability Use and Fit | 25 | Sources establish platform constraints. Code changes and CLI checks exercise different failure modes. |
| Model and Reasoning-Effort Discipline | 20 | Known model family is recorded. Exact variant and effort remain unverified. |
| Working Result and Engineering Craft | 15 | Runnable APKs, paise arithmetic, duplicate prevention, review state, and local storage. |
| Problem Worth Solving and Originality | 10 | A private note added before paying can be linked to a later bank alert without counting the transaction twice. |

## Submission deliverables

- Public GitHub repository with commit history and `AGENTS.md`. Public hosting is pending.
- Codex Evidence Pack. This file records the build stages and verification.
- Runnable Android APKs. Follow the demo walkthrough in the README.
