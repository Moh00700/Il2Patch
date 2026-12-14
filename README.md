<div align="center">

<img src="docs/images/icon.png" width="150" alt="Il2Patch logo">

# Il2Patch

**A hex / assembly patcher for `libil2cpp.so`, built for offline Unity games you own.**
Open the game, find the function you want, patch it, save. All on your phone.

<a href="https://github.com/Moh00700/Il2Patch/actions/workflows/build.yml"><img src="https://github.com/Moh00700/Il2Patch/actions/workflows/build.yml/badge.svg" alt="build status"></a>
<img src="https://img.shields.io/badge/platform-Android_8.0%2B-green?logo=android" alt="Android 8.0+">
<img src="https://img.shields.io/badge/Kotlin-1.9.24-7F52FF?logo=kotlin" alt="Kotlin 1.9.24">
<a href="https://github.com/Moh00700/Il2Patch/releases/latest"><img src="https://img.shields.io/github/v/release/Moh00700/Il2Patch?label=release" alt="latest release"></a>
<a href="https://github.com/Moh00700/Il2Patch/releases"><img src="https://img.shields.io/github/downloads/Moh00700/Il2Patch/total?label=downloads" alt="downloads"></a>
<a href="https://github.com/Moh00700/Il2Patch/commits/main"><img src="https://img.shields.io/github/last-commit/Moh00700/Il2Patch" alt="last commit"></a>
<img src="https://img.shields.io/badge/CPU-arm64--v8a_%7C_armeabi--v7a-blue" alt="arm64-v8a | armeabi-v7a">
<img src="https://img.shields.io/badge/IL2CPP_metadata-24.2--31_%7C_39-orange" alt="IL2CPP metadata 24.2-31 | 39">

Get the latest build from [Releases](https://github.com/Moh00700/Il2Patch/releases/latest).
Each release has a `SHA256SUMS.txt` so you can [check your download](SECURITY.md#verifying-a-download).

[Quick start](#quick-start) · [FAQ](#faq--troubleshooting) · [Report a bug](https://github.com/Moh00700/Il2Patch/issues/new/choose) · [Contributing](CONTRIBUTING.md) · [Security](SECURITY.md)

---

## What it does

Unity games compiled with IL2CPP keep their game logic as native code inside `libil2cpp.so`. Things like **gems, coins, health, ads and premium status** live inside functions in that file.

**Il2Patch finds those functions by their NAME and lets you change what they do.**

| You want... | Il2Patch does... |
|---|---|
| Infinite gems | Make `GetGems()` always return `999999` |
| No ads | Make ad checks report "no ads" |
| Free Premium | Make `IsPremium()` always return `true` |
| God mode | Make `IsDead()` always return `false` |

> **Use only on offline, single-player games you own, on your own copy, for your own use.**
>
> Il2Patch only suggests functions that **return a value** (a number, true or false). Functions that return nothing (`void`) are skipped. Values that a game server controls cannot be changed this way.

---

## Screenshots

<p align="center">
  <img src="docs/images/start.jpg" width="32%" alt="Start tab: import an APK or the extracted files">
  <img src="docs/images/analyse.jpg" width="32%" alt="Analyse results and technical details">
  <img src="docs/images/find.jpg" width="32%" alt="Find tab: a suggestion with Apply fix">
</p>
<p align="center">
  <img src="docs/images/patch-value.jpg" width="32%" alt="Patch tab: make a function return a value">
  <img src="docs/images/patch-list.jpg" width="32%" alt="Patch tab: patch list">
  <img src="docs/images/patch-search.jpg" width="32%" alt="Patch tab: byte pattern search">
</p>

---

## Quick start

1. **Start tab**: tap **Import from APK** and pick the game's `.apk`, `.apks`, `.xapk` or `.apkm`. Both files are found automatically. Or, if you already extracted them, import `libil2cpp.so` and `global-metadata.dat` from a folder with the two rows below. Only one route works at a time. **Close loaded files** switches between them.
2. **Find tab**: tap **Analyse**, then **Apply fix** on a suggestion (or **Edit** to change the value first).
3. **Start tab, Save patched file**: for an APK tap **Build patched APK**, for a plain `.so` tap **Save a copy**.

### Installing a patched APK
Android only installs an update if it is signed with the same key as the installed app. Il2Patch signs patched APKs with **your own key, generated on your device** (never a shared one), so:

- The first time, **uninstall the original game**, then install the patched APK. Game saves are usually lost, so back them up first.
- Later patched builds signed with the same key install over the previous patched one without uninstalling.
- **Settings > Signing key** can export your key to a password-protected `.il2key` file and import it again, so the same key survives reinstalling Il2Patch or moving to a new phone. Keep that file and its password safe: anyone who has both can sign APKs as you. Older installs start with a phone-locked key that cannot be exported; switch to a portable key there once.
- A patched APK you share with someone else is signed with your phone's key, so they must uninstall their copy first too.
- **Split APK bundles** (`.apks`, `.xapk`, `.apkm`): every split is re-signed with the same key. Install the result with a split-APK installer such as SAI.

After building, a dialog offers **Install** and **Share** straight away.

---

## The tabs

### Start
| Item | What it does |
|---|---|
| **Import from APK** | Pick an APK or split bundle, and both files are extracted for you. |
| **libil2cpp.so / global-metadata.dat** | Import extracted files from a folder (not APKs). Greyed out while an APK is loaded, and the APK button is greyed out while folder files are loaded. |
| **Undo last / Undo all** | Remove the last patch, or every patch of this session. |
| **Files info** | Size, ELF type, SHA and whether patches are applied. |
| **Save patched file** | **Build patched APK** (APK sources) or **Save a copy** (`.so`). |
| **Backup** | A pristine copy is saved when you load a file. Only the newest 3 are kept, identical files are stored once. **Backups** lets you restore or delete them, and **Verify all** re-checks your patches. |
| **Recently patched** | One tap to reuse an earlier patch in the Patch tab. |

### Find
Reads `global-metadata.dat` + `libil2cpp.so` and lists functions that probably control something useful.

```
RESOURCES                      RVA 0x1A2B3C
Player.GetGems
Always returns 999999 (int)
returns int  Getter: the game reads...
[ Apply fix ] [ Edit ] [ Copy ] [ star ]
```

| Control | What it does |
|---|---|
| **Analyse** | Scans the game's own classes and methods. Unity and .NET library code is skipped. Takes 10-60 seconds on big games. |
| **Technical details** | A summary of what was found: metadata version, assemblies, type table. Problems are marked in colour. **Copy report** copies it, with your app and Android version, for a bug report. |
| **Group / Category / Filter / Sort** | Narrow the list. Category lets you tick several. Filter: All / Patched / New. Sort: By category, Best match first, Name A–Z or Address. |
| **Search suggestions** | Matches class, method, RVA, category and return type. Search history is kept. |
| **Apply fix** | Patches right now. A Snackbar offers **Undo** for a few seconds. |
| **Edit** | Fills the Patch tab with this function so you can change the value first. |
| **Show more** | Shows 25 more results. |
| **Patch selected** | Patches every suggestion you ticked. |

### Patch
Edits the function at the **target address** at the top.

| Field | What to type |
|---|---|
| **Function address (hex)** | e.g. `1A2B3C`, from Find or Ghidra. No `0x`. |
| **RVA — ON = address from Find, OFF = raw file offset** | ON = address from Il2CppDumper / Find. OFF = raw file offset from a hex editor. |

| Segment | What it does |
|---|---|
| **Value** | Make the function return a value (long / int / bool / float / double). Easiest, use this first. Presets can be saved, applied, exported and imported. |
| **Bytes** | Write hex (`1F 20 03 D5`) or assembly (`mov w0, #1; ret`). **Read bytes** shows what is really at the address first. |
| **List** | One patch per line, see below. **Profiles…** saves, loads, exports and imports whole lists. |
| **Search** | Find by byte pattern with `??` wildcards, useful after a game update moves the addresses. |

**Patch list format** (numbers in hex):
```
# comment
1A2B3C: mov w0, #1; ret
1A2B50: 1F 20 03 D5
1A2B60: 00 00 80 52 => 20 00 80 52
1A2B70: return long 10000
find FD 7B ?? A9 +4: nop
```
Tap **Check** first: it only tests the list and changes nothing. Then tap **Apply list**. Nothing is applied if any line fails.

### Settings
| Setting | What it does |
|---|---|
| **Theme** | System / Dark / Light. |
| **Saving** | ON (default) = each patch is written **straight into the original `.so` you picked**. OFF = your original stays untouched until you tap Save a copy. Only affects `.so` files. APKs change only when you tap Build patched APK. If the file is read-only, changes stay in the app. **Backups** on the Start tab can put the original back. |
| **Patch defaults** | Use RVA by default. |
| **Falling effects** | Turn the falling gems animation on or off. |
| **Clear cache** | Deletes metadata and APK copies the app keeps. Game saves are not touched. |
| **Copy diagnostics** | Copies the app version, device, file names, the last analyser report and the recent log, for a bug report. |
| **Open-source licences** | Shows the licences of the libraries and fonts the app uses. |
| **Check for updates** | Looks for a newer release on GitHub. This is the only thing the app uses the internet for. |

---

## 📚 All 21 Categories Explained

| # | Category | Colour | What it finds | Example patch |
|---|---|---|---|---|
| 1 | 💎 **Resources** | Green | Gems, coins, gold, cash, tickets | `GetGems() → 999999` |
| 2 | 📺 **Ads** | Orange | ShowAd, RewardedAd, Banner | `ShowAd() → false` |
| 3 | 👑 **Premium** | Purple | IsPremium, IsVIP, HasSubscription | `IsPremium() → true` |
| 4 | 🔓 **Unlocks** | Blue | IsUnlocked, HasSkin, HasLevel | `IsUnlocked() → true` |
| 5 | ⏳ **Timers** | Teal | Cooldown, Regen, WaitTime | `GetCooldown() → 0` |
| 6 | 🎓 **Tutorial** | Brown | Tutorial, Onboarding, RateUs | `ShowTutorial() → false` |
| 7 | 🏆 **Achievements** | Gold | Achievement, Trophy, Stars | `HasAchievement() → true` |
| 8 | ❤️ **God Mode** | Red | TakeDamage, Die, Health | `IsDead() → false` |
| 9 | ⚔️ **Damage** | Dark Orange | Attack, Damage, Power | `GetDamage() → 999999` ⚠️ *Not a true multiplier — flat override* |
| 10 | 📈 **Stats** | Violet | XP, Level, Strength, Skill | `GetXP() → 999999` |
| 11 | 🔫 **Weapons** | Dark Red | Ammo, Weapon, Reload, Durability | `GetAmmo() → 999999` |
| 12 | 💨 **Movement** | Teal-Blue | Speed, Jump, Dash, Sprint | `GetSpeed() → 999999` ⚠️ *Too big can break physics* |
| 13 | 👹 **Enemy** | Purple | Enemy, Boss, Spawn, Difficulty | `GetEnemyCount() → 0` |
| 14 | 🗺️ **Map** | Green | Map, Fog, Vision, Camera, Zoom | `GetVision() → 999999` |
| 15 | 💾 **Save** | Brown | Save, Load, Checkpoint, Profile | `HasSave() → true` ⚠️ *Never patch Save/Load blindly* |
| 16 | 🛒 **Shop** | Orange | Shop, Price, Gacha, Summon, Pack | `GetPrice() → 0` |
| 17 | 📅 **Daily** | Pink | Daily, Quest, Event, Reward, Mail | `CanClaim() → true` |
| 18 | ⚙️ **Settings** | Grey | Debug, Cheat, Config, FPS | `IsDebug() → true` ⚠️ *Debug flags can crash* |
| 19 | 🚗 **Vehicle** | Slate | Car, Pet, Mount, Building, Farm | `GetVehicleSpeed() → 999999` |
| 20 | 🟢 **Bars** | Mint | Energy, Stamina, Mana, Shield, Hunger | `GetEnergy() → 999999` |
| 21 | 🛡️ **Integrity** | Indigo | Root, emulator, debugger, tamper and signature checks | `IsRooted() → false`, `IsSignatureValid() → true` ⚠️ *Patched copies can trip these checks* |

---

## 🧠 How Hints Work (Important)

Il2Patch guesses from **function NAMES only**. It does NOT read the game's logic.

- `GetGems()` → probably returns gems ✅
- `IsPremium()` → probably returns premium status ✅
- `GetSomething()` → might be something else ❌

**Always test in-game after patching.** If the game crashes or the value doesn't change, tap **Undo** in the Snackbar, or Start → Undo last.

### Damage Is NOT A Multiplier
`GetDamage() → 999999` sets damage to a fixed 999999. It does NOT multiply your real damage by 999999. If the game caps damage, or uses a different function for real damage, this patch will look like it "does nothing".

---

## FAQ / Troubleshooting

| Problem | Fix |
|---|---|
| **Analyse finds nothing** | Use the `global-metadata.dat` from the SAME version of the game. |
| **Analyse fails or something breaks** | Open **Technical details > Copy report**, or **Settings > Copy diagnostics**, and send it with your issue. It lists the app and Android version, the file names, the analyser report and the recent log. It contains no file paths. |
| **Apply fix does nothing in-game** | The game may not use that getter, or checks server-side. Try another function or use Ghidra. |
| **Game crashes after patch** | Undo the last patch. You patched something the game needs (e.g. `Save()` or `Debug()`). |
| **Patch says "runs past end"** | The address is wrong. Check the RVA switch: ON = address from Find, OFF = raw file offset. |
| **Patched APK won't install** | Uninstall the original app first. The signature differs. |
| **Saves lost after installing** | Expected, Android removes app data when the signature changes. Back up first. |
| **Backups use a lot of space** | Start > Backup > Backups > Delete all. Only the newest 3 are kept. |

---

## For developers

```
app/src/main/java/app/il2patch/
├── MainActivity.kt   # Activity: state, lifecycle, file/permission results
├── AppShell.kt       # Header, bottom navigation, page switching
├── StartTab.kt       # Start tab: pick files, Analyse, technical details
├── FindTab.kt        # Find tab: suggestions, search, filters, patch-all
├── PatchOps.kt       # Patch tab, applying patches, history, undo, batch
├── Profiles.kt       # Profiles, presets, smart (name-based) profiles
├── FileHandling.kt   # Open/close files, backups, metadata, save copy / build APK
├── SettingsTab.kt    # Settings and licences
├── UpdateCheck.kt    # In-app updates and changelog
├── Dialogs.kt        # Styled dialogs: what's new, update, download, licences, architecture picker
├── DocParsers.kt     # Changelog / licence parsers and small text helpers (unit tested)
├── BatchReport.kt    # Batch result summary
├── ResultReport.kt   # Single patch result summary
├── UiStyle.kt        # Colours, drawables, fonts
├── UiWidgets.kt      # Buttons, cards, chips, dropdowns
├── Common.kt         # Toasts, status, logging, background jobs
├── UiModels.kt       # Small shared classes
├── SmartProfile.kt   # Name-based patch matching and search query
├── TechReport.kt     # Parses the technical details report
├── Hints.kt          # Name-based suggestions, 21 categories
├── Asm.kt            # ARM64/ARM32 assembler
├── Il2CppDump.kt     # Reads global-metadata.dat + libil2cpp.so, ELF parsing
├── Patcher.kt        # Reads/writes the working copy, journal for Undo
├── Hex.kt            # Hex dump / parse
├── ApkTools.kt       # APK / split-bundle extract, rebuild, sign (per-device key)
├── AppState.kt       # Shared app state
├── PatchService.kt   # Foreground service for long builds
└── Il2PatchApp.kt    # Application setup and temp-file cleanup
```

**Build:** Android Studio > Sync > Run, or `gradle assembleDebug` with Gradle 8.7+ installed. Min SDK 26, target SDK 34, Kotlin 1.9.24, JDK 17.

**Releases:** the GitHub Actions workflow builds and signs a release APK with your keystore. Add these repository secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`. The release tag is `v1.0.<run number>`.

---

## Project

- [Report a bug or suggest an idea](https://github.com/Moh00700/Il2Patch/issues/new/choose)
- [Contributing](CONTRIBUTING.md) · [Code of conduct](CODE_OF_CONDUCT.md) · [Security policy](SECURITY.md)
- [Changelog](CHANGELOG.md)

## License

All rights reserved, see [LICENSE](LICENSE). You may use the released app for personal use. Copying or redistributing the source code needs written permission.

## Legal

Use this only on **offline, single-player games you own**, to modify **your own copy**, for **your own use**.
Do not use it to cheat in online / multiplayer games, to bypass payments in a way that harms developers, or to redistribute patched APKs.
The authors are not responsible for bans, lost saves, or broken games. **Back up before patching.**
</div>
