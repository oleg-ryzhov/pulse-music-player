# Pulse

Local-music player for Android: Kotlin, Compose, Media3, Room, DataStore, WorkManager. Personal project.

## Commands

- Test and build: `./gradlew testDebugUnitTest assembleDebug` (PowerShell: `.\gradlew.bat ...`)
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- Install: `adb install -r <apk>`. If adb is not on PATH, it is in `platform-tools` under the `sdk.dir` in `local.properties`.
- CI: `.github/workflows/build.yml` runs the same tests and build on every push.

## Rules

- `engine/` is pure Kotlin with no Android imports, so it can be unit tested on the JVM. Keep it that way, and add tests for changes there.
- Database changes need a real Room migration. Never use destructive migration: it would wipe the user's tags, playlists and events.
- No Hilt. Dependencies are wired by hand in `AppContainer`.
- Always comment the code: a short KDoc on every class and function that isn't obvious, and a reason wherever the code does something unexpected. Plain English.
- Keep the documentation in step with the app, in the same commit as the change: `README.md` explains the app, `docs/VERSIONS.txt` explains every version in plain words for the user.
- Do not guess library versions or APIs. Check `gradle/libs.versions.toml` and the current docs.

## Plan and handoff

The current plan is `docs/new-year-plan.md`; it wins over anything older. Deadline: December 31, 2026.

`HANDOFF.md` is long. Read its CURRENT STATUS block, then only the sections you need.

The handoff was written for a chat assistant that could not build. On this PC you can edit, build and install directly, so ignore its section 0 rules 3, 4, 5 and 12, and the AI tool limits in section 3.
