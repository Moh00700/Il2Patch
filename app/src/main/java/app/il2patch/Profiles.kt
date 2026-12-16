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
    themedDialog().setTitle("Export profile as file")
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
    val input = EditText(this).apply { hint = "Profile name, e.g. MyGame — gems + no ads" }.also { tintEdit(it) }
    themedDialog().setTitle("Save patch profile").setView(input)
        .setPositiveButton("Save") { _, _ ->
            val name = input.text.toString().trim()
            if (name.isEmpty()) return@setPositiveButton toast("Type a name first")
            if (batchField.text.isEmpty()) return@setPositiveButton toast("Patch list is empty — nothing to save")
            val names = (profileNames() + name).distinct()
            val ed = prefs.edit().putString("profile_names", names.joinToString("|||"))
                .putString("profile::$name", batchField.text.toString())
            currentGameId()?.let { ed.putString("profile_fp::$name", it) }
            ed.apply()
            toast("Profile saved: $name")
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.loadProfile() {
    val names = profileNames()
    if (names.isEmpty()) return toast("No saved profiles yet")
    themedDialog().setTitle("Load patch profile")
        .setItems(names.toTypedArray()) { _, i -> applyProfileChecked(names[i]) }.setNeutralButton("Delete…") { _, _ ->
            themedDialog().setTitle("Delete a profile")
                .setItems(names.toTypedArray()) { _, j ->
                    val name = names[j]
                    prefs.edit().remove("profile::$name").remove("profile_fp::$name")
                        .putString("profile_names", (profileNames() - name).joinToString("|||")).apply()
                    toast("Deleted profile: $name")
                }.setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.showPresets() {
    themedDialog().setTitle("Presets")
        .setItems(presets.map { it.first }.toTypedArray()) { _, i -> bytesField.text = presets[i].second }
        .setNegativeButton("Close", null).show()
}

// Phase 2: structured preset name + RVA + type + value, prefs JSON, exportable.
internal fun MainActivity.presetList(): MutableList<JSONObject> =
    try { val a = org.json.JSONArray(prefs.getString("presets_v2", "[]") ?: "[]"); MutableList(a.length()) { a.getJSONObject(it) } }
    catch (_: Exception) { mutableListOf() }

internal fun MainActivity.savePresetList(l: List<JSONObject>) { prefs.edit().putString("presets_v2", org.json.JSONArray(l).toString()).apply() }

internal fun MainActivity.saveCurrentAsPreset() {
    val input = EditText(this).apply { hint = "Preset name, e.g. Infinite Gems" }.also { tintEdit(it) }
    themedDialog().setTitle("Save current patch as preset").setView(input)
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
    themedDialog().setTitle("Apply preset — 1 tap")
        .setItems(l.map { "${it.optString("name")}  •  ${it.optString("rva")} → ${it.optString("value")}" }.toTypedArray()) { _, i ->
            val j = l[i]; offsetField.text = j.optString("rva"); rvaSwitch.isChecked = true
            val ti = types.indexOf(j.optString("type")); if (ti >= 0) selectType(ti); valueField.text = j.optString("value"); goPatch(0)
            toast("Preset loaded: ${j.optString("name")} — tap Patch function")
        }.setNeutralButton("Delete…") { _, _ ->
            themedDialog().setTitle("Delete a preset")
                .setItems(l.map { it.optString("name") }.toTypedArray()) { _, k -> val nl = presetList(); nl.removeAt(k); savePresetList(nl); toast("Deleted preset") }
                .setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.exportPresetDialog() {
    val l = presetList(); if (l.isEmpty()) return toast("No presets to export")
    themedDialog().setTitle("Export preset as .json")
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
    val input = EditText(this).apply { hint = "Profile name, e.g. Gems + no ads"; setPadding(dp(20), dp(8), dp(20), dp(8)) }.also { tintEdit(it) }
    themedDialog().setTitle("Save smart profile").setView(input)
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
    themedDialog().setTitle("Apply smart profile")
        .setItems(l.map { it.optString("name") + "  •  " + it.getJSONArray("entries").length() }.toTypedArray()) { _, i ->
            val j = l[i]; val r = SmartProfile.resolve(entriesOf(j), st.suggestions)
            if (r.matched.isEmpty()) {
                themedDialog().setTitle("Nothing matched")
                    .setMessage("None of the ${r.missing.size} functions in this profile exist in the loaded game. Is it the same game?").setPositiveButton("OK", null).show()
                return@setItems
            }
            val msg = StringBuilder("Will patch ${r.matched.size}:\n")
            r.matched.take(30).forEach { (e, s) -> msg.append("\n${s.cls}.${s.method} → ${e.kind.ifEmpty { "ret" }} ${e.value}") }
            if (r.matched.size > 30) msg.append("\n… and ${r.matched.size - 30} more")
            if (r.missing.isNotEmpty()) { msg.append("\n\nNot found, skipped (${r.missing.size}):"); r.missing.take(15).forEach { msg.append("\n${it.cls}.${it.method}") } }
            themedDialog().setTitle("Apply \"${j.optString("name")}\"?").setMessage(msg.toString())
                .setPositiveButton("Patch ${r.matched.size}") { _, _ -> applyAllInCategory(r.matched.map { (e, s) -> SmartProfile.withSavedValue(e, s) }) }
                .setNegativeButton("Cancel", null).show()
        }.setNeutralButton("Delete…") { _, _ ->
            themedDialog().setTitle("Delete a smart profile")
                .setItems(l.map { it.optString("name") }.toTypedArray()) { _, k -> val nl = smartProfiles(); nl.removeAt(k); saveSmartProfiles(nl); toast("Deleted profile") }
                .setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.exportSmartProfile() {
    val l = smartProfiles(); if (l.isEmpty()) return toast("No smart profiles to export")
    themedDialog().setTitle("Export smart profile as .json")
        .setItems(l.map { it.optString("name") }.toTypedArray()) { _, i ->
            pendingSmartExport = l[i]
            createDoc(MainActivity.REQ_EXPORT_SMART, "application/json", l[i].optString("name").replace(Regex("[^A-Za-z0-9._-]"), "_") + "_smart_profile.json")
        }.setNegativeButton("Cancel", null).show()
}

// One menu instead of four profile buttons: named profiles inside the app, or as .json files.
internal fun MainActivity.showProfilesMenu() {
    val items = arrayOf("Save this list as a profile", "Load a profile", "Export a profile as a file", "Import a profile from a file", "Share a profile as text", "Import a recipe from text")
    themedDialog().setTitle("Profiles").setItems(items) { _, i ->
        when (i) {
            0 -> saveProfile()
            1 -> loadProfile()
            2 -> exportProfile()
            3 -> pickText(MainActivity.REQ_IMPORT_PROFILE)
            4 -> shareRecipe()
            else -> importRecipeText()
        }
    }.setNegativeButton("Close", null).show()
}

/** Fingerprint of the loaded game file (build-id, or size), or null when nothing is loaded. */
internal fun MainActivity.currentGameId(): String? = AppState.patcher?.file?.let { try { ElfId.fingerprint(it) } catch (_: Exception) { null } }

/** Loads a profile into the Patch list; warns first if it was saved for another version of the game. */
internal fun MainActivity.applyProfileChecked(name: String) {
    fun load() {
        batchField.text = prefs.getString("profile::$name", "") ?: ""
        goPatch(2); toast("Loaded profile: $name — tap Check first")
    }
    val saved = prefs.getString("profile_fp::$name", null); val now = currentGameId()
    if (saved != null && now != null && saved != now) {
        themedDialog().setTitle("Different game version")
            .setMessage("This profile was saved for ${ElfId.short(saved)}, but the loaded file is ${ElfId.short(now)}. Addresses may point at different code after a game update. Use Check first, or load it anyway?")
            .setPositiveButton("Load anyway") { _, _ -> load() }.setNegativeButton("Cancel", null).show()
    } else load()
}

internal fun MainActivity.shareRecipe() {
    val names = profileNames(); if (names.isEmpty()) return toast("No saved profiles yet")
    themedDialog().setTitle("Share a profile as text").setItems(names.toTypedArray()) { _, i ->
        val name = names[i]
        val text = Recipe.encode(name, prefs.getString("profile_fp::$name", "") ?: "", prefs.getString("profile::$name", "") ?: "")
        try {
            startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), "Share recipe"))
        } catch (e: Exception) { toast("Could not open the share sheet") }
    }.setNegativeButton("Cancel", null).show()
}

internal fun MainActivity.importRecipeText() {
    val input = EditText(this).apply { hint = "Paste the recipe text here"; minLines = 5; gravity = android.view.Gravity.TOP }.also { tintEdit(it) }
    // Convenience: if the clipboard already holds a recipe, put it in the box.
    try {
        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val t = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (Recipe.decode(t) != null) input.setText(t)
    } catch (_: Exception) { }
    themedDialog().setTitle("Import a recipe").setView(input)
        .setPositiveButton("Import") { _, _ ->
            val d = Recipe.decode(input.text.toString()) ?: return@setPositiveButton toast("That is not an Il2Patch recipe")
            val names = (profileNames() + d.name).distinct()
            val ed = prefs.edit().putString("profile_names", names.joinToString("|||")).putString("profile::${d.name}", d.patches)
            if (d.game.isNotBlank()) ed.putString("profile_fp::${d.name}", d.game)
            ed.apply()
            applyProfileChecked(d.name)
        }.setNegativeButton("Cancel", null).show()
}
