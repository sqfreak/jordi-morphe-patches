# Flightradar24 11.18.0 compatibility notes

This document records what changed for **11.18.0** (`versionCode 111800000`). The repository
pins one version at a time and now targets 11.18.0. The re-derivation procedure, the
`UserFeatures` field map and the reasoning behind the patches are still in
[`flightradar-11.16.1.md`](flightradar-11.16.1.md).

## Class mapping (11.16.1 → 11.18.0)

All obfuscated names are R8 output and change on every release.

| Purpose | 11.16.1 | 11.18.0 |
|---|---|---|
| Account wrapper (`User`) | `Le2j;` | `Lpej;` |
| Account data (`UserData`) | `Ln3j;` | `Lxfj;` |
| Feature flags (`UserFeatures`) | `Lu3j;` | `Legj;` |
| Feature strings (`UserFeaturesResponse`) | `Lv3j;` | `Lfgj;` |
| Tier mapper | `Lm3j;` | `Lwfj;` |
| User facade (interface) | `Ll3j;` (`Lk3j;`) | `Lvfj;` (`Lufj;`) |
| Tier enum | `Lhhh;` | `Lpsh;` |

The facade method names (`M`, `k`, `x`, `c`, `w`, `J`) and the `UserFeatures` fields `a` to `E`
are unchanged. The field map was checked against the generated `toString`.

## Changes

* **The tier enum shifted by one field.** `h` was Business in 11.16.1; in 11.18.0 `h` is Gold and
  Business is `i`. The hard-coded name still resolved, so the patch applied cleanly and
  returned the wrong tier. The patch now finds the constant through the `"BUSINESS"` name in
  the enum's `<clinit>`.
* **Bookmarks moved and lost their path strings.** The models moved from
  `com.flightradar24free.entity` to `com.flightradar24free.feature.bookmarks`, and the
  `/bookmarks` paths became a configured base URL plus a suffix. The fingerprints now use the
  class name suffix and the token message, and the patch writes the resolved response class
  into the extension.
* **The bookmarks tab checks the login twice.** `Lzm2;.z0` resolves the tab state and
  `Llm2$b;.a` fills the four lists. Both must be patched. The second reads only the Silver and
  Gold limits.

## Logged-out gates

These checks test for a missing account before they look at the tier or the feature flags, so
the tier patches alone do not cover logged-out users:

* **Adverts:** `Lvfj;.G()Z` returns true when nobody is logged in or `isAdvertsEnabled` is set. It
  is patched to return false.
* **Upgrade button:** the login observer `Lnkb;.a` shows "Unlock 60+ features" whenever nobody is
  logged in, and only consults `J()` otherwise. The logged-out branch is removed.

## Verification performed

On 2026-12-29 the patch sources were compiled with `kotlinc` against the patcher bundled in
Morphe Desktop 2.8.0 and the classes were swapped into the `patches-1.0.1.mpp` bundle, reusing
its unchanged extension. `./gradlew buildAndroid` was **not** run. All four patches applied to
11.18.0 with `--validate`.

Tested on an armeabi-v7a device running Android 13, logged out:

* the map renders with a custom `mapsApiKey`, and aircraft and the flight panel load;
* no advert requests were logged and the upgrade button is hidden;
* an aircraft bookmark can be added and survives an app restart.

The splits used here came from Google Play for an Android 13 device and declare `minSdkVersion`
32, so Morphe reports that the target declares no `minSdk`. Play generates splits per Android
version, and store listings give Android 10 as the minimum, so `minSdk` is left unset.

Not tested: arm64 and x86 devices, a logged-in account, flight, airport and location bookmarks,
sorting and deleting bookmarks, the panel star, and the weather radar layer.

## Additional verification in this fork

On 2026-12-31 the tree was also built with `./gradlew buildAndroid` and the resulting
bundle was applied to the 11.18.0 `base.apk` with `PatcherConfig(validate = true)`.
All four Flightradar patches applied without exceptions:

```
PATCH RESULT: Bookmarks without account exception=null
PATCH RESULT: Open data for premium fields exception=null
PATCH RESULT: Open weather radar exception=null
PATCH RESULT: Unlock Business Premium exception=null
```

The patched DEX was checked for the expected edits: `w()` returns `0`, `J()` returns
`1`, the tier mapper returns `"Business"` and the dynamically resolved Business enum
constant, and the `Legj` constructor carries the `tempFeatures` hook.
