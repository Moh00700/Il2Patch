# Contributing to Il2Patch

Thanks for helping. Il2Patch is a patcher for **offline, single-player Unity (IL2CPP) games you own**.
Contributions that help with online cheating, bypassing payments, or redistributing patched games will not be accepted.

## Ways to help

- **Report a bug.** Use the *Bug report* form. In the app, tap **Settings → Copy diagnostics** and paste it. It contains no file paths.
- **Suggest a feature or a hint.** Use the *Feature request* form. For a missing hint, give the function name (for example `GetStamina`) and what it should become.
- **Report a game that does not work.** Use the *Game compatibility* form with the architecture and metadata version from **Technical details**.
- **Improve the docs.** Fixes to the README and FAQ are welcome.

## Code contributions

The source is under an **all-rights-reserved licence** (see [LICENSE](LICENSE)). Before sending a pull request,
open an issue or discussion first so we can agree on the change. By opening a pull request you confirm that
you wrote the change yourself and that it may be included in Il2Patch under the project's licence.

Please keep a pull request focused on one change.

### Build and test

```
gradle testDebugUnitTest     # pure JVM tests: assembler, patcher, parsers
gradle assembleDebug         # debug APK
```

Requirements: JDK 17, Gradle 8.7+, Android SDK 34. Min SDK is 26.

### Code style

- Kotlin, 4-space indent, no wildcard imports.
- UI is built in code with the helpers in `UiStyle.kt` and `UiWidgets.kt`. Reuse them (`card`, `btn`, `hint`, `dialogShell`) instead of new styles.
- Logic that does not need Android (parsers, assembler, analyser) stays in plain Kotlin files and gets a unit test in `app/src/test`.
- Never commit game files: `.so`, `.dat`, `.apk`, `.apks`, `.xapk`, `.zip`. They are in `.gitignore` on purpose.
- Do not add network calls other than the existing update check.

### Pull request checklist

- [ ] One focused change
- [ ] Tests added or updated for logic changes
- [ ] No game files, keys or passwords in the diff
- [ ] CHANGELOG line suggested in the PR description (one line per change)
