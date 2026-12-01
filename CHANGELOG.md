## Il2Patch — What's new

- FIX: Category is now exactly ONE category at a time — the "All categories" option is gone, and picking a Group moves Category to that group's first category instead of showing the whole group. Search still searches across all categories. Filters card and dropdown panel now use the same black card colour as the Scan card, not gray
- FIX: Void functions are no longer "useless" — a void method whose patch disables it (e.g. Ads LoadInterstitial) now stays in the regular list, and Show useless only shows non-void noop. Unity/System is now exclusive: regular list = game code only, Unity switch = Unity only, never both, using the exact RVA set instead of name guessing that hid game classes named *UnityUI
