package app.il2patch

import android.widget.EditText
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONObject

// Patch profiles, presets and smart profiles (name-based).
// These are extension functions of MainActivity: same code as before, moved out of the 3,000-line class.

// 7. Patch profiles per game — the whole Patch-list text saved under a name.
internal fun MainActivity.profileNames(): List<String> =
    (prefs.getString("profile_names", "") ?: "").split("|||").filter { it.isNotEmpty() }

// 4. NEW: profiles as shareable .json files. Prefs-only profiles die when app data
// is cleared — a file survives, and can be sent to someone with the same game.
internal fun MainActivity.exportProfile() {
    val names = profileNames()
    if (names.isEmpty()) return toast("No saved profiles yet")
    MaterialAlertDialogBuilder(this).setTitle("Export profile as file")
        .setItems(names.toTypedArray()) { _, i ->
            pendingProfileExport = names[i]
            createDoc(MainActivity.REQ_EXPORT_PROFILE, "application/json", names[i].replace(Regex("[^A-Za-z0-9._-]"), "_") + "_profile.json")
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.importProfileJson(text: String) {
    try {
        val j = JSONObject(text)
        val name = j.getString("name"); val patches = j.getString("patches")
        if (name.isBlank() || patches.isBlank()) return toast("That file is not an Il2Patch profile")
        val names = (profileNames() + name).distinct()
        prefs.edit().putString("profile_names", names.joinToString("|||")).putString("profile::$name", patches).apply()
        batchField.text = patches; goPatch(2)
        toast("Imported profile: $name — tap Check first")
    } catch (e: Exception) { toast("Could not read that profile file: ${e.message}") }
}

internal fun MainActivity.saveProfile() {
    val input = EditText(this).apply { hint = "Profile name, e.g. MyGame — gems + no ads" }
    MaterialAlertDialogBuilder(this).setTitle("Save patch profile").setView(input)
        .setPositiveButton("Save") { _, _ ->
            val name = input.text.toString().trim()
            if (name.isEmpty()) return@setPositiveButton toast("Type a name first")
            if (batchField.text.isEmpty()) return@setPositiveButton toast("Patch list is empty — nothing to save")
            val names = (profileNames() + name).distinct()
            prefs.edit().putString("profile_names", names.joinToString("|||"))
                .putString("profile::$name", batchField.text).apply()
            toast("Profile saved: $name")
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.loadProfile() {
    val names = profileNames()
    if (names.isEmpty()) return toast("No saved profiles yet")
    MaterialAlertDialogBuilder(this).setTitle("Load patch profile")
        .setItems(names.toTypedArray()) { _, i ->
            val name = names[i]
            batchField.text = prefs.getString("profile::$name", "") ?: ""
            goPatch(2); toast("Loaded profile: $name — tap Check first")
        }.setNeutralButton("Delete…") { _, _ ->
            MaterialAlertDialogBuilder(this).setTitle("Delete a profile")
                .setItems(names.toTypedArray()) { _, j ->
                    val name = names[j]
                    prefs.edit().remove("profile::$name")
                        .putString("profile_names", (profileNames() - name).joinToString("|||")).apply()
                    toast("Deleted profile: $name")
                }.setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.showPresets() {
    MaterialAlertDialogBuilder(this).setTitle("Presets")
        .setItems(presets.map { it.first }.toTypedArray()) { _, i -> bytesField.text = presets[i].second }
        .setNegativeButton("Close", null).show()
}

// Phase 2: structured preset name + RVA + type + value, prefs JSON, exportable.
internal fun MainActivity.presetList(): MutableList<JSONObject> =
    try { val a = org.json.JSONArray(prefs.getString("presets_v2", "[]") ?: "[]"); MutableList(a.length()) { a.getJSONObject(it) } }
    catch (_: Exception) { mutableListOf() }

internal fun MainActivity.savePresetList(l: List<JSONObject>) { prefs.edit().putString("presets_v2", org.json.JSONArray(l).toString()).apply() }

internal fun MainActivity.saveCurrentAsPreset() {
    val input = EditText(this).apply { hint = "Preset name, e.g. Infinite Gems" }
    MaterialAlertDialogBuilder(this).setTitle("Save current patch as preset").setView(input)
        .setPositiveButton("Save") { _, _ ->
            val name = input.text.toString().trim(); if (name.isEmpty()) return@setPositiveButton toast("Type a name first")
            if (offsetField.text.isBlank() || valueField.text.isBlank()) return@setPositiveButton toast("Fill Address + Value first (Value tab)")
            val j = JSONObject().put("name", name).put("rva", offsetField.text.trim()).put("type", selectedType()).put("value", valueField.text.trim())
            val l = presetList(); l.removeAll { it.optString("name") == name }; l.add(j); savePresetList(l)
            toast("Preset saved: $name")
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.applyPresetDialog() {
    val l = presetList(); if (l.isEmpty()) return toast("No presets yet — fill Address + Value, then Save as preset")
    MaterialAlertDialogBuilder(this).setTitle("Apply preset — 1 tap")
        .setItems(l.map { "${it.optString("name")}  •  ${it.optString("rva")} → ${it.optString("value")}" }.toTypedArray()) { _, i ->
            val j = l[i]; offsetField.text = j.optString("rva"); rvaSwitch.isChecked = true
            val ti = types.indexOf(j.optString("type")); if (ti >= 0) selectType(ti); valueField.text = j.optString("value"); goPatch(0)
            toast("Preset loaded: ${j.optString("name")} — tap Patch function")
        }.setNeutralButton("Delete…") { _, _ ->
            MaterialAlertDialogBuilder(this).setTitle("Delete a preset")
                .setItems(l.map { it.optString("name") }.toTypedArray()) { _, k -> val nl = presetList(); nl.removeAt(k); savePresetList(nl); toast("Deleted preset") }
                .setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.exportPresetDialog() {
    val l = presetList(); if (l.isEmpty()) return toast("No presets to export")
    MaterialAlertDialogBuilder(this).setTitle("Export preset as .json")
        .setItems(l.map { it.optString("name") }.toTypedArray()) { _, i ->
            pendingPresetExport = l[i]
            createDoc(MainActivity.REQ_EXPORT_PRESET, "application/json", l[i].optString("name").replace(Regex("[^A-Za-z0-9._-]"), "_") + "_preset.json")
        }.setNegativeButton("Cancel", null).show()
}

// ---------- SMART PROFILES: patches remembered by class + method name, not address ----------
// The old profiles above store raw addresses and break on a game update. These store the
// function names, so after an update Analyse once, then "Apply profile" patches the same
// functions at their new addresses. Functions that no longer exist are listed, never guessed.
internal fun MainActivity.smartProfiles(): MutableList<JSONObject> =
    try { val a = org.json.JSONArray(prefs.getString("smart_profiles", "[]") ?: "[]"); MutableList(a.length()) { a.getJSONObject(it) } }
    catch (_: Exception) { mutableListOf() }

internal fun MainActivity.saveSmartProfiles(l: List<JSONObject>) { prefs.edit().putString("smart_profiles", org.json.JSONArray(l).toString()).apply() }

internal fun MainActivity.entriesOf(j: JSONObject): List<ProfileEntry> {
    val a = j.getJSONArray("entries")
    return List(a.length()) { val o = a.getJSONObject(it)
        ProfileEntry(o.getString("cls"), o.getString("method"), o.optString("params"), o.optString("ret"), o.getString("kind"), o.getString("value")) }
}

internal fun MainActivity.saveSmartProfile() {
    val list = appliedSugs.values.toList()
    if (list.isEmpty()) return toast("Patch some suggestions first. A profile remembers what you patched in Find.")
    val labels = list.map { "${it.cls}.${it.method} → ${it.patch()}" }.toTypedArray()
    val checked = BooleanArray(list.size) { true }
    val input = EditText(this).apply { hint = "Profile name, e.g. Gems + no ads"; setPadding(dp(20), dp(8), dp(20), dp(8)) }
    MaterialAlertDialogBuilder(this).setTitle("Save smart profile").setView(input)
        .setMultiChoiceItems(labels, checked) { _, i, c -> checked[i] = c }
        .setPositiveButton("Save") { _, _ ->
            val name = input.text.toString().trim()
            if (name.isEmpty()) return@setPositiveButton toast("Type a name first")
            val chosen = list.filterIndexed { i, _ -> checked[i] }
            if (chosen.isEmpty()) return@setPositiveButton toast("Tick at least one patch")
            val arr = org.json.JSONArray()
            for (s in chosen) arr.put(JSONObject().put("cls", s.cls).put("method", s.method).put("params", s.params).put("ret", s.ret).put("kind", s.kind).put("value", s.value))
            val j = JSONObject().put("name", name).put("app", "Il2Patch").put("game", st.srcName).put("saved", System.currentTimeMillis()).put("entries", arr)
            val l = smartProfiles(); l.removeAll { it.optString("name") == name }; l.add(j); saveSmartProfiles(l)
            toast("Saved \"$name\" with ${chosen.size} patch(es)")
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.applySmartProfile() {
    val l = smartProfiles(); if (l.isEmpty()) return toast("No smart profiles yet")
    if (st.dump == null || st.suggestions.isEmpty()) return toast("Run Analyse first, then apply a profile")
    if (st.patcher == null) return toast("Open a file first")
    MaterialAlertDialogBuilder(this).setTitle("Apply smart profile")
        .setItems(l.map { it.optString("name") + "  •  " + it.getJSONArray("entries").length() }.toTypedArray()) { _, i ->
            val j = l[i]; val r = SmartProfile.resolve(entriesOf(j), st.suggestions)
            if (r.matched.isEmpty()) {
                MaterialAlertDialogBuilder(this).setTitle("Nothing matched")
                    .setMessage("None of the ${r.missing.size} functions in this profile exist in the loaded game. Is it the same game?").setPositiveButton("OK", null).show()
                return@setItems
            }
            val msg = StringBuilder("Will patch ${r.matched.size}:\n")
            r.matched.take(30).forEach { (e, s) -> msg.append("\n${s.cls}.${s.method} → ${e.kind.ifEmpty { "ret" }} ${e.value}") }
            if (r.matched.size > 30) msg.append("\n… and ${r.matched.size - 30} more")
            if (r.missing.isNotEmpty()) { msg.append("\n\nNot found, skipped (${r.missing.size}):"); r.missing.take(15).forEach { msg.append("\n${it.cls}.${it.method}") } }
            MaterialAlertDialogBuilder(this).setTitle("Apply \"${j.optString("name")}\"?").setMessage(msg.toString())
                .setPositiveButton("Patch ${r.matched.size}") { _, _ -> applyAllInCategory(r.matched.map { (e, s) -> SmartProfile.withSavedValue(e, s) }) }
                .setNegativeButton("Cancel", null).show()
        }.setNeutralButton("Delete…") { _, _ ->
            MaterialAlertDialogBuilder(this).setTitle("Delete a smart profile")
                .setItems(l.map { it.optString("name") }.toTypedArray()) { _, k -> val nl = smartProfiles(); nl.removeAt(k); saveSmartProfiles(nl); toast("Deleted profile") }
                .setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.exportSmartProfile() {
    val l = smartProfiles(); if (l.isEmpty()) return toast("No smart profiles to export")
    MaterialAlertDialogBuilder(this).setTitle("Export smart profile as .json")
        .setItems(l.map { it.optString("name") }.toTypedArray()) { _, i ->
            pendingSmartExport = l[i]
            createDoc(MainActivity.REQ_EXPORT_SMART, "application/json", l[i].optString("name").replace(Regex("[^A-Za-z0-9._-]"), "_") + "_smart_profile.json")
        }.setNegativeButton("Cancel", null).show()
}

// One menu instead of four profile buttons: named profiles inside the app, or as .json files.
internal fun MainActivity.showProfilesMenu() {
    val items = arrayOf("Save this list as a profile", "Load a profile", "Export a profile as a file", "Import a profile from a file")
    MaterialAlertDialogBuilder(this).setTitle("Profiles").setItems(items) { _, i ->
        when (i) {
            0 -> saveProfile()
            1 -> loadProfile()
            2 -> exportProfile()
            else -> pickText(MainActivity.REQ_IMPORT_PROFILE)
        }
    }.setNegativeButton("Close", null).show()
}
