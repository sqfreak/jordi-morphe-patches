# Flightradar24 11.18.0 compatibility notes

This document records why the Flightradar24 patches changed for **11.18.0**
(`versionCode 111800000`, package `com.flightradar24free`, APKM bundle) and how to
re-derive the anchors the next time Flightradar24 ships a version.

The repository now targets **11.18.0 only**. The previous target was 11.16.1; its
notes remain in `docs/flightradar-11.16.1.md`.

## Short version

* Every account/feature model class was renamed by R8 again, but the method names,
  parameter shapes and field layout are unchanged.
* The tier enum fields shifted by one: `Business` is now field `i` instead of `h`.
  `Lvfj;` (the user repository) and `Lwfj;` (the tier mapper) keep the same method
  names (`w`/`J` gates, `M`/`k`/`x`/`c` tier checks, `b` String mapper, `a` enum
  mapper).
* Bookmarks models moved from `com.flightradar24free.entity` to
  `com.flightradar24free.feature.bookmarks.data` / `...usecase`. The provider now
  appends `/sort` and `/bulk` to a base URL that already ends in `/bookmarks`, so
  the provider-list fingerprint matches only the empty-token exception message.
  The extension's `BookmarksResponse` class name was updated.
* Open data and open weather fingerprints still resolve without changes.

## APK identity

| | 11.16.1 | 11.18.0 |
|---|---|---|
| versionCode | 111610000 | 111800000 |
| base APK | `base.apk` in APKM | `base.apk` in APKM |
| dex files | classes.dex … classes4.dex | classes.dex … classes4.dex |

`patches/src/main/kotlin/app/template/patches/shared/Constants.kt` carries the
versionCode map.

## Account model mapping (11.16.1 → 11.18.0)

All names on the right are **R8 output** and can change on any build. Do not treat
them as stable API; re-derive them with the procedure in the 11.16.1 notes.

| Purpose | 11.16.1 | 11.18.0 |
|---|---|---|
| Account wrapper (`User`) | `Le2j;` | `Lpej;` |
| Legacy session / account data (`UserData`) | `Ln3j;` | `Lxfj;` |
| Feature strings from the server (`UserFeaturesResponse`) | `Lv3j;` | `Lfgj;` |
| Feature flags consumed by the UI (`UserFeatures`) | `Lu3j;` | `Legj;` |
| Tier mapper | `Lm3j;` | `Lwfj;` |
| User facade / repository | `Ll3j;` (interface `Lk3j;`) | `Lvfj;` (interface `Lufj;`) |
| Tier enum | `Lhhh;` | `Lpsh;` |

### Tier and gate methods (11.18.0, `Lvfj;` / interface `Lufj;`)

| Semantic | Method |
|---|---|
| `isGold` | `Lvfj.M()Z` |
| `isBusiness` | `Lvfj.k()Z` |
| `isSilver` | `Lvfj.x()Z` |
| `isBasic` | `Lvfj.c()Z` |
| `isFreeUser` (null account → true) | `Lvfj.w()Z` |
| `isPayingUser` (inverse, inlined) | `Lvfj.J()Z` |
| feature object accessor | `Lvfj.p()Legj;` |
| tier string | `Lwfj.b(Lpej;)Ljava/lang/String;` |
| tier enum | `Lwfj.a(Lpej;)Lpsh;` |
| platform (not tier) | `Lwfj.c(Lpej;)Lw5j;` |

`Lpsh;` constants are `e=UNKNOWN`, `f=Basic` (rank `c`=1), `g=Silver` (2),
`h=Gold` (3), `i=Business` (4), `j=Contributor` (5). **Business moved to field
`i`**, so `FlightradarUnlockBusinessPatch` now emits
`sget-object ..., Lpsh;->i:Lpsh;`.

The free/paying gates still short-circuit on a null account, compare the rank with
`if-le`, and `J()` still ends in `xor-int/2addr`. No fingerprint change was needed.

## UserFeatures field map (11.18.0, `Legj;`)

The primary constructor still has 31 primitive parameters and the field order is
**unchanged** from 11.16.1 (`a`..`E`, same meaning and same `e` adverts flag).
No extension change was needed.

## Fingerprint changes (11.16.1 → 11.18.0)

File: `patches/src/main/kotlin/app/template/patches/flightradar/FlightradarFingerprints.kt`

| Fingerprint | Change |
|---|---|
| Tier checks, tier mappers, tier enum, gates, `UserFeatures` constructor | unchanged filters; resolve to the new renamed classes |
| Open-data clickhandler and weather fingerprints | unchanged; still resolve |

File: `patches/src/main/kotlin/app/template/patches/flightradar/FlightradarLocalBookmarksPatch.kt`

| Fingerprint | Change |
|---|---|
| `BOOKMARKS_RESPONSE` | now `Lcom/flightradar24free/feature/bookmarks/data/BookmarksResponse;` |
| `BOOKMARK_TYPE` | now `Lcom/flightradar24free/feature/bookmarks/usecase/BookmarkType;` |
| `BookmarksProviderListFingerprint` | only checks the `Token login or url is empty` literal; `/bookmarks` is part of the base URL |
| `BookmarksProviderSortFingerprint` | string is now `/sort?tokenLogin=`; parameter uses the new `BookmarkType` path |
| `BookmarksUseCaseBulkFingerprint` | string is now `/bulk?tokenLogin=` |
| `BookmarksTabStateFingerprint`, Gson stubs, bulk/cast and login-collector handling | unchanged; still resolve |

`extensions/.../Fr24Bookmarks.java`:

* `BOOKMARKS_RESPONSE_CLASS` is now
  `com.flightradar24free.feature.bookmarks.data.BookmarksResponse`.

## Verification performed

On 2026-12-31 the patch set was compiled with `./gradlew buildAndroid` and the
resulting `patches-1.0.1.mpp` was applied to the 11.18.0 `base.apk` from the APKM
with `PatcherConfig(validate = true)`. All four Flightradar patches executed
without exceptions:

```
PATCH RESULT: Bookmarks without account exception=null
PATCH RESULT: Open data for premium fields exception=null
PATCH RESULT: Open weather radar exception=null
PATCH RESULT: Unlock Business Premium exception=null
```

The patched DEX was checked for the expected edits: `w()` returns `0`, `J()` returns
`1`, the tier mapper returns `"Business"` and `Lpsh;->i`, and the `Legj` constructor
carries the `tempFeatures` hook. The verification checklist in
`docs/flightradar-11.16.1.md` remains valid for this release.
