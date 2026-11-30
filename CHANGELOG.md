# Il2Patch — What's new

## Latest
- NEW: In-app updates — Settings > Check for updates, plus an automatic check on app open (once a day). If a newer Release exists, a dialog shows the release notes and downloads the APK — no browser needed
- FIX: Settings > What's new button did nothing — it cleared the version, then the dialog thought it was a first install and hid itself. Now it forces the dialog open
- FIX: About version now matches the Release (v1.0.<run>) — build.gradle.kts reads VERSION_NAME / VERSION_CODE from the workflow

## Earlier
- Find: SEARCH SUGGESTIONS box under Search history — searches Class, Method, RVA, category, return type
- Find: cards now show Class: / Method: on two lines, no more one long name
- Find: SHOWING line removed, search under FIX removed
- Start: metadata no longer loads before you tap Continue — Files Info shows No Files Loaded until then
- Settings: last card no longer hides under the bottom nav
- Timestamped backups — last 5 kept, restore any date
- Verify All patches + SHA shown in Files Info
- Presets: save Address + Type + Value, 1-tap apply, export/import .json
- Find: search history + Patched / Unpatched filter
- Metadata check: rejects files that aren't global-metadata.dat
