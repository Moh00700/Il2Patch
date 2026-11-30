# Il2Patch — What's new

## Latest
- FIX: Unity/System leak — Include Unity/System in Settings is now a live gate, not just an Analyse-time option. With it OFF, Unity/System suggestions are hidden from the Find list, Unity-only view, Review list, and Add shown to Batch — even if the current list was analysed earlier with it ON. No re-Analyse needed
- FIX: Unity/System buttons hidden when the switch is OFF — Unity/System only and Review Unity/System list are not shown at all, instead of sitting there tappable and showing Unity data anyway. Flip the switch ON and they come back
- FIX: Analyser now filters Unity/System by class name too, not just by image name — a Unity or System class living inside the game's own assembly used to slip past the image check and show up with the switch OFF
- FIX: Review Unity/System and Unity/System only refuse to open when the switch is OFF, instead of showing the list anyway
- FIX: Update dialog — Download button showed one letter per line (D / o / w / n / l / o / a / d). The dialog root had no width, so the weighted button got ~0 width. Root + button row are now full width, all 3 buttons share the row by weight, single-line, and the notes area now shows ALL Latest items instead of cutting at 1400 chars (it already scrolls)
- FIX: Build failed with `Repeated 'private'` at MainActivity.kt:1983 — a helper inserted before `dedupByRva` had split its `private` modifier across two declarations. Fixed, `dedupByRva` keeps its `private`
