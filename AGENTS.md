# Kidhar Gaya

Kidhar Gaya is an Android ledger for UPI payments, personal notes, and Indian bank SMS.

- Run `./gradlew testStandardDebugUnitTest testSmsCaptureDebugUnitTest lintStandardDebug lintSmsCaptureDebug :app:assembleStandardDebug :app:assembleSmsCaptureDebug` before handing off changes. Use `gradlew.bat` on Windows.
- Keep amounts in integer paise and keep raw SMS and payment notes on-device. The UPI handoff must never contain the private note.
- Preserve the distinction between a pending UPI handoff, an SMS candidate, and a posted ledger entry. A provider's activity result or an SMS must never mark a payment successful by itself.
- Keep the standard build free of SMS permissions. The SMS capture flavor may accept new alerts after opt-in. Fixture messages must use synthetic data.
- Record material decisions, Codex capabilities, identified models, reasoning effort when available, and verification outcomes in `EVIDENCE.md`. Record only observed settings and results.
