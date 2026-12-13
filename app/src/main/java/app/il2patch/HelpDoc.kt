package app.il2patch

/** Text for the in-app Help screen and the first-run tips (pure data, so it can be tested). */
object HelpDoc {
    class Item(val question: String, val answer: String)

    val steps = listOf(
        "Start: tap Choose APK or bundle and pick the game (or load libil2cpp.so and global-metadata.dat).",
        "Find: tap Analyse. Il2Patch lists functions that look like gems, ads, premium and more.",
        "Apply fix on a card, then test in the game. Undo is always one tap away.",
        "Save: build a patched APK (Start) or save the .so, then install and play."
    )

    val items = listOf(
        Item("How do I patch a game?",
            "1. Start → Choose APK or bundle.\n2. Find → Analyse.\n3. Pick a suggestion and tap Apply fix.\n4. Start → Build patched APK, then install it.\nStart with the green \"Safe\" cards and test after each one."),
        Item("Analyse finds nothing or very little",
            "The game may not be a Unity IL2CPP game, or its code is protected. Check Find → Show technical details: it shows the metadata version, the architecture and any problems. If it says the metadata does not match the library, you picked files from different versions."),
        Item("I patched something but nothing changed in the game",
            "Names are only hints. Try a different suggestion, or a similar one in the same class. Some values are kept on a server or checked again later, and those cannot be changed offline."),
        Item("The game crashes or closes after patching",
            "Tap Undo on the last patch and test again. Patching several functions at once makes it hard to find the one that broke it, so patch one at a time. Cards marked Risky can crash a game. Also try the Integrity category: some games close when they notice a changed file."),
        Item("What does Integrity mean?",
            "These are checks for root, emulators, debuggers, tampering and signatures. A patched APK has a new signature, so a game may refuse to run. Setting these checks to the \"all fine\" answer can help. They are guesses from the function names, so test them."),
        Item("The patched APK will not install",
            "Uninstall the original game first: Android will not replace an app that was signed with a different key. Back up your game data if it matters. Split bundles (.apks, .xapk) must be installed together; use the Build button on Start."),
        Item("Which phones and games work?",
            "Android 8.0 and newer. Games must use Unity with IL2CPP. 64-bit ARM (arm64-v8a) and 32-bit ARM (armeabi-v7a) can be patched. x86 and x86_64 files cannot."),
        Item("What is a smart profile?",
            "A saved list of patches stored by function name instead of address. When the game updates, load the new version, run Analyse and apply the profile: Il2Patch finds the same functions again. It tells you which ones it could not find."),
        Item("How do I undo changes?",
            "Patch history on Start lists every patch of this session; undo one or all of them. A backup of the original file is kept in the app folder (the newest 3)."),
        Item("Is my game data sent anywhere?",
            "No. Patching and analysis work offline. The internet is used only to check for and download updates, and the update is verified before you can install it."),
        Item("Only for offline games",
            "Il2Patch is meant for single-player games you own. Do not use it to cheat in online games or to get paid content for free in apps that rely on a server.")
    )
}
