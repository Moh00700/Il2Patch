## Il2Patch — What's NEW

- 32-bit libraries: patching by address needs Analyse first so Thumb/ARM mode is known (raw hex still works).

- Patching now supports armeabi-v7a (Thumb) libraries as well as arm64-v8a; the mode is detected per function.

- Files Info shows the library architecture (arm64-v8a / armeabi-v7a / x86); 32-bit gets a Thumb warning, x86 libraries can't be patched.
