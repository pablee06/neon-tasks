# NYXO 1.39 – Intelligence Core Foundation

- App version raised from 1.38 (versionCode 39) to 1.39 (versionCode 40).
- Room database upgraded from version 10 to 11 through a non-destructive migration.
- Added local, user-controlled long-term memory entries with categories, source, confidence, timestamps, optional expiry, deactivation and deletion.
- Added exact duplicate handling for memory entries.
- Added a shared intelligence context component that retrieves relevant active memories for a query.
- Connected relevant saved memories to the existing Gemini chat system prompt. Current user messages take precedence over stored memories.
- Added an AI action audit log with idempotency keys and explicit proposed/approved/executed/failed/cancelled states. This records and controls action lifecycle; it does not independently execute calendar or task actions.
- Existing task, inbox, calendar, chat and update code has been retained.

## Verification status

- Source archive integrity: to be checked after packaging.
- Database migration: SQL and Room entity definitions reviewed for matching columns and indices.
- Android Gradle build: not run in this environment because the project has no Gradle wrapper and no installed Gradle distribution / Android SDK configured.
- Device, Gemini API and update-installation tests: not run.

The new memory store is a foundation. Automatic extraction of durable facts from conversations and its management UI are planned for the next implementation phase; this release does not claim those features are complete.
