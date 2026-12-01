## Il2Patch — What's new

- FIX: Find dropdowns looked black and unprofessional — the open menu was the stock Android PopupMenu (pitch-black, square corners, narrow, no selected highlight). It is now a styled bottom-sheet panel: rounded 20dp, #303030 card background, selected row lavender text + ✓. Closed pills are lighter (#404040) with a visible border, and the filters card is #303030 — lighter than the page, not darker
- FIX: Switch pills wrapped to 2–3 lines ("Show / useless", "Unity/ / System / only") because the full-size switch ate the width. Switches are scaled to 0.75×, labels are single-line 12sp with ellipsis, pills are fixed 48dp — so both pills stay on one line, side by side, exactly like the demo
