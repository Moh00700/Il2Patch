## Il2Patch — What's new

- NEW: GROUP / CATEGORY / FILTER are pill dropdowns in one card (lavender caps label above, dark pill field, lavender chevron, grey helper line below). Show useless and Unity/System only are switch pills (ON = filled lavender + dark text), Search history is a pill dropdown in the same card, and a "Showing N of M" line (N in lavender) updates under the search box
- FIX: Dropdowns are real dropdowns now — the first pass used AutoCompleteTextView, which filtered its own list by the current value (tapping "All" only showed items containing "All"). It now uses pill + PopupMenu, so tapping opens the full list. paintFilterButtons() also no longer early-returns now the All / Patched / New buttons are gone, so Show useless / Unity still update
