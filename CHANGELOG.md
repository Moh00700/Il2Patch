# Il2Patch — What's new

## Latest
- FIX: Unity/System leak — Include Unity/System in Settings is now a live gate, not just an Analyse-time option. With it OFF, Unity/System suggestions are hidden from the Find list, Unity-only view, Review list, and Add shown to Batch — even if the current list was analysed earlier with it ON. No re-Analyse needed
- FIX: Unity/System buttons hidden when the switch is OFF — Unity/System only and Review Unity/System list are not shown at all, instead of sitting there tappable and showing Unity data anyway. Flip the switch ON and they come back
- FIX: Analyser now filters Unity/System by class name too, not just by image name — a Unity or System class living inside the game's own assembly used to slip past the image check and show up with the switch OFF
- FIX: Review Unity/System and Unity/System only refuse to open when the switch is OFF, and tell you to turn it ON in Settings and Analyse again, instead of showing the list anyway

## Earlier
- FIX: What's new dialog — LATEST and EARLIER are real headers again, with a blank line between every item, so it no longer shows as one solid wall of bullets
- FIX: What's new fetch now tries the main branch, then master — a wrong branch used to 404 and silently fall back to the old header-less text
- FIX: Start — Clear history button is hidden when Patch history is empty, instead of showing a button that does nothing
- FIX: Start — row titles show their full text on up to 2 lines (global-metadata.dat, Undo last change) — never cut off with … so you can always tell what a row does
- FIX: Start — Backup text no longer shows the /backups/ folder path, just "in the app folder"
- FIX: Every tab — bottom padding cut from 120dp to 96dp, so there's less empty space after the last card, while the last card still clears the floating nav bar
- NEW: In-app updates — Settings > Check for updates, plus an automatic check on app open (once a day). If a newer Release exists, a dialog shows the release notes and downloads the APK — no browser needed
- FIX: Settings > What's new button did nothing — it cleared the version, then the dialog thought it was a first install and hid itself. Now it forces the dialog open
- FIX: About version now matches the Release (v1.0.<run>) — build.gradle.kts reads VERSION_NAME / VERSION_CODE from the workflow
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
