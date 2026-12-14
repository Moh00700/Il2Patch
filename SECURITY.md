# Security Policy

## Supported versions

Only the **latest release** receives fixes. Please update from
[Releases](https://github.com/Moh00700/Il2Patch/releases/latest) (or from inside the app:
Settings → Check for updates) before reporting a problem.

## Reporting a vulnerability

Please **do not open a public issue** for a security problem.

Use GitHub's private report instead:
**Security tab → [Report a vulnerability](https://github.com/Moh00700/Il2Patch/security/advisories/new)**.

Include:
- what the problem is and what it lets an attacker do,
- the app version (Settings → About) and your Android version,
- steps to reproduce, or a sample file if one is needed.

You can expect a first reply within about a week. Fixes ship as a new release, and
you will be credited in the release notes unless you prefer not to be.

## What counts

Examples of things worth reporting:
- the update check or update install accepting a file that is not signed with the app's key,
- a crafted APK, bundle, `libil2cpp.so` or `global-metadata.dat` that makes the app write outside its own folders or run code,
- another app being able to read files the app shares.

Not a vulnerability: a patched game crashing, a game server rejecting a patched client,
or the app being unable to patch a given game.

## How the app protects you

- Patching and analysis are fully **offline**. The internet permission is used only for the update check and update download.
- A downloaded update is installed only if it is the Il2Patch package **and** is signed with the same key as the installed app.
- Patched APKs are signed with a key generated on your own device. It is stored in the app's private storage (excluded from cloud backup) and can be exported only as a password-protected file (PBKDF2 + AES-GCM). Older installs use an Android Keystore key that cannot leave the phone.
- The app shares a single file through its file provider: the downloaded update APK.
- Game files are never uploaded anywhere.

## Verifying a download

Each release has a `SHA256SUMS.txt` file. Compare it with your download:

```
sha256sum Il2Patch-v1.0.N.apk
```
