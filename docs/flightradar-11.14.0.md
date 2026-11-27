# Flightradar24 11.14.0 compatibility notes

This document records why the Flightradar24 patches changed for **11.14.0**
(`versionCode 111400000`, package `com.flightradar24free`, APKM bundle) and how to
re-derive the anchors the next time Flightradar24 ships a version.

The repository now targets **11.14.0 only**. Before this change it targeted 11.12.0
only; the project has always pinned a single version at a time.

## Short version

* Open data, open weather, bookmarks and the DNS patch still match 11.14.0.
* “Unlock Business Premium” needed the account layer re-anchored because the whole
  account / feature model moved and became obfuscated.
* The four tier checks (`Gold`, `Business`, `Silver`, `Basic`) still match because
  they only use a boolean return type, `PUBLIC|FINAL`, no parameters and the tier
  string. They now live on a different (obfuscated) class.
* `UserFeatures` no longer has `is*Enabled()` / `get*()` methods. It is a plain
  boolean/int data holder now, so the patch hooks its constructor and the extension
  overwrites the final fields by reflection.

## APK identity

| | 11.12.0 | 11.14.0 |
|---|---|---|
| versionCode | 111200000 | 111400000 |
| base APK | `base.apk` in APKM | `base.apk` in APKM |

`patches/src/main/kotlin/app/template/patches/shared/Constants.kt` carries the
versionCode map.

## Account model mapping (11.12.0 → 11.14.0)

All names on the right are **R8 output** and can change on any build. Do not treat
them as stable API; re-derive them with the procedure at the end of this file.

| Purpose | 11.12.0 | 11.14.0 |
|---|---|---|
| Account wrapper (`success`, `message`, `responseCode`, `userData`) | `models/account/UserData` | `Lmii;` |
| Legacy session (`idUser`, `identity`, `subscriptions`, `features`, `accountType`, …) | `models/account/UserSessionData` | `Luji;` |
| New account response model | – | `Lyji;` (`UserDataResponse`) |
| Wrapper around the new response | – | `Lymi;` (`UserResponse`) |
| Feature strings from the server | `models/account/UserFeatures` | `Ldki;` (`UserFeaturesResponse`) |
| Feature flags consumed by the UI (booleans/ints) | `models/account/UserFeatures` | `Lcki;` (`UserFeatures`) |
| Tier mapper | `Lsvg;` | `Ltji;` |
| User facade / repository | `Laug;` | `Lsji;` (implements interface `Lrji;`) |
| Tier enum | `Laug$a;` | `Lgzg;` |
| Subscription item | `models/account/UserDataSubscriptionsItem` | `Qyg;` / `Lozg;` (via `La0h;` / `Lb0h;`) |

The string→boolean conversion happens in
`Lzmi.b(Lymi;)Lmii;`: it reads the `Ldki;` strings (`"enabled"`, `"full"`) and calls
the `Lcki;` primary constructor.

11.12.0 also overwrote the session’s `accountType` / `subscriptionKey` strings. That
hook was dropped because the fields are now obfuscated and no premium gate reads
them: tier decisions come from the patched `Ltji;` mappers and the `Lsji;` checks.
Only analytics / subscription-display code reads `subscriptionKey` (`Lsji.h()`).


### Tier and gate methods (11.14.0, `Lsji;` / interface `Lrji;`)

| Semantic | Method |
|---|---|
| `isGold` | `Lsji.M()Z` |
| `isBusiness` | `Lsji.k()Z` |
| `isSilver` | `Lsji.x()Z` |
| `isBasic` | `Lsji.c()Z` |
| `isFreeUser` (null account → true) | `Lsji.w()Z` |
| `isPayingUser` (inverse, inlined) | `Lsji.J()Z` |
| feature object accessor | `Lsji.p()Lcki;` |
| tier string | `Ltji.b(Lmii;)Ljava/lang/String;` |
| tier enum | `Ltji.a(Lmii;)Lgzg;` |
| platform (not tier) | `Ltji.c(Lmii;)Lj9i;` |

`Lgzg;` constants are `d=UNKNOWN`, `e=Basic` (rank `b`=1), `f=Silver` (2),
`g=Gold` (3), `h=Business` (4), `i=Contributor` (5). **Business is still field `h`**,
so the patch can keep emitting `sget-object ..., Lgzg;->h:Lgzg;`.

`w()` and `J()` both short-circuit on a null account *before* calling the tier
mapper. That is why patching the tier mapper alone is not enough for logged-out
users: both gates must be patched too. `J()` is distinguishable from `w()` because
`J()` ends in `xor-int/2addr`.

## UserFeatures field map (11.14.0, `Lcki;`)

The field order matches the 31-parameter primary constructor; the names below are
the R8 names observed in 11.14.0. The extension sets:

* all booleans to `true`, except `e` (adverts) to `false`;
* the ints to the same limits the 11.12.0 extension used.

| Field | Type | Meaning |
|---|---|---|
| `a` | Z | `isMapInfoAircraftFull` (squawk/FIR panel) |
| `b` | I | `mapLabelsRows` |
| `c` | I | `mapFiltersMax` |
| `d` | Z | `isFiltersCategoriesEnabled` |
| `e` | Z | `isAdvertsEnabled` (kept `false`) |
| `f` | Z | `isMapLayerWeatherVolcanoEnabled` |
| `g` | Z | `isMapLayerNavdataEnabled` |
| `h` | I | `historyFlightKml` |
| `i` | I | `userAlertsMax` |
| `j` | I | `userBookmarksMax` |
| `k` | Z | `isMapLayerWeatherEnabled` |
| `l` | Z | `isMapLayerWeatherSatelliteEnabled` |
| `m` | Z | `isMapLayerWeatherRadarEnabled` |
| `n` | Z | `isMapLayerWeatherAirmetEnabled` |
| `o` | Z | `isMapLayerWeatherHighLevelEnabled` |
| `p` | Z | `isMapLayerWeatherWindEnabled` |
| `q` | Z | `isMapLayerWeatherLightningEnabled` |
| `r` | Z | `isMapLayerAtcEnabled` |
| `s` | Z | `isMapLayerTracksOceanicEnabled` |
| `t` | Z | `isMapLayerWeatherInCloudTurbulenceEnabled` |
| `u` | Z | `isMapLayerWeatherClearAirTurbulenceEnabled` |
| `v` | Z | `isMapLayerWeatherIcingEnabled` |
| `w` | Z | `isMapLayerWeatherNorthAmericanRadarEnabled` |
| `x` | Z | `isMapLayerWeatherAustralianRadarEnabled` |
| `y` | I | `historyPlaybackDays` |
| `z` | Z | `isFull3dEnabled` |
| `A` | Z | `isAirportPanelRunwayDetailsEnabled` |
| `B` | Z | `isAirportPanelMovementsPerDayEnabled` |
| `C` | Z | `isAirportPanelRunwayUsageEnabled` |
| `D` | Z | `isAirportPanelLatestEventsEnabled` |
| `E` | I | `airportFlightHistory` |

The default `Lcki;` instance returned for a logged-out user has most flags `false`,
so the constructor hook is essential. All constructors delegate to the 31-parameter
primary constructor, and `Lsji.p()` builds the logged-out default through the same
constructor.

One behavioural nuance: the old 11.12.0 patch forced `hasAlerts()` to `true` even
when logged out. The 11.14.0 equivalent (`Lsji.N()`) also requires the account to be
present (`H()`), so alerts stay off while logged out. Creating alerts is server
account-bound anyway, so this does not remove a usable feature; it is noted here so
the difference is not mistaken for a regression.

## Fingerprint changes

File: `patches/src/main/kotlin/app/template/patches/flightradar/FlightradarFingerprints.kt`

| Fingerprint | 11.12.0 anchor | 11.14.0 anchor / change |
|---|---|---|
| `UserIsGoldFingerprint` | `Laug.p()` | unchanged filters; matches `Lsji.M()` |
| `UserIsBusinessFingerprint` | `Laug.n()` | unchanged filters; matches `Lsji.k()` |
| `UserIsSilverFingerprint` | `Laug.r()` | unchanged filters; matches `Lsji.x()` |
| `UserIsBasicFingerprint` | `Laug.m()` | unchanged filters; matches `Lsji.c()` |
| `EcfGetSubscriptionTierFingerprint` | `Lsvg.b(UserData)String` + `UserDataSubscriptionsItem.getName` | `Ltji.b(Lmii)String`; knows only `STATIC|PUBLIC|FINAL`, `String` return, one reference parameter and the `"Basic"` literal |
| `EcfGetSubscriptionTierEnumFingerprint` | return type ended in `$a;` | `Ltji.a(Lmii)Lgzg;`; detected structurally as a static mapper that calls a same-class, same-parameter static method returning `String`. The custom check also rejects JDK parameter types (`Ljava/*`), because Didomi has `(String)` helpers that otherwise collide |
| `UserIsFreeFingerprint` | static `Lsvg.d(UserData)Z` | instance `Lsji.w()Z`; same `IF_EQZ` + tier-enum call + `IGET_BYTE` + `IF_GT` shape, **no** `xor-int/2addr` |
| `UserIsPayingFingerprint` | derived from `e()` | new; same shape as `w()` but **with** `xor-int/2addr` (`Lsji.J()`) |
| `UserIsAdvertsEnabledFingerprint` / `UserHasAlertsFingerprint` | methods on `Laug` | removed: there are no methods anymore; ads/alerts are handled by the `Lcki;` field values (`e=false`, `i=60`) |
| `UserFeaturesIs*` / `UserFeaturesGet*` | methods on `UserFeatures` | removed: flags are fields now |
| `UserFeaturesConstructorFingerprint` | no-arg `UserFeatures.<init>` | 31-parameter primary constructor of `Lcki;`, located by its `toString` prefix `"UserFeatures("` |
| `UserDataGetUserDataFingerprint` | `UserData.getUserData()` | removed; no longer needed |

The tier-enum fingerprint deliberately excludes the platform mapper
`c(Lmii)Lj9i;`: that method reads fields directly and does not invoke a
String-returning mapper on the same class.

## Other patches on 11.14.0

Verified still matching; no edits were needed:

* **Open data** – `ClickhandlerData.<init>` signature, `ClickhandlerAircraftInfo`
  fields and `EmsData` fields are unchanged.
* **Open weather** – three `UrlTileProvider` subclasses remain; the weather one still
  uses the 256-pixel literal and has `a(III)URL`; the `prefWx*` auth parser is
  unchanged.
* **Bookmarks** – `/bookmarks` list/sort/bulk methods, the throw-block layout, the
  bookmarks-tab `FeatureData.getLimit*` method, Gson `j`/`d` and the login-collector
  structure are unchanged. Only the continuation class was renamed (`Lz14;` →
  `Lvc4;`), which no fingerprint depends on.
* **Bypass private DNS** – unaffected.

The Flightradar patches depend on `flightradarUnlockBusinessPatch`, so they only run
when that patch resolves.

## Re-deriving the model on the next version bump

1. Extract `classes*.dex` from `base.apk` inside the APKM.
2. Find the feature model by the Kotlin `toString` literals: search constant strings
   for `UserFeatures(`, `UserFeaturesResponse(`, `User(success=`, `UserData(idUser=`.
   The class containing `UserFeatures(` is the boolean domain model; the one with
   `UserFeaturesResponse(` is the server string model.
3. Dump the model's `toString` and primary constructor. The constructor parameter
   order matches the field order; pair it with the `toString` labels to rebuild the
   boolean/int map.
4. Find the tier mapper: a `public static final` method with one reference parameter
   returning `String`, containing the literal `"Basic"`. The enum mapper is the
   `public static final` method with the same parameter list whose return type is an
   enum and which invokes that String mapper on the same class. Do **not** patch the
   platform mapper (it returns a different enum and does not call the String mapper).
5. Find the free/paying gates: `public final Z ()Z` methods containing
   `IF_EQZ`, a static tier-enum call, `IGET_BYTE` of the tier rank and `IF_GT`.
   The one with `xor-int/2addr` is the paying gate; the one without is the free gate.
6. Find the tier checks by searching for `public final Z ()Z` methods containing the
   literals `"Gold"`, `"Business"`, `"Silver"`, `"Basic"`.
7. Re-check whether the `UserFeatures` primary constructor parameter count or field
   order changed; update `mockBooleanUserFeatures` in
   `extensions/.../FlightradarHelper.java` if it did.

Useful ad-hoc technique: parse each DEX with `androguard` (Python) and print
`method.get_access_flags_string()`, `method.get_descriptor()`, and the instruction
outputs (`ins.get_name()`, `ins.get_output()`). The `toString` literals and the
constructor/field order are the most reliable anchors because they survive R8
renaming.

## Verification performed

On 2026-11-27 the built `patches-1.28.0.mpp` was merged with
`app.morphe.patcher.apk.ApkMerger` from the 11.14.0 APKM and applied with
`PatcherConfig(validate = true)` (which requires every fingerprint to match at most
one method). All four Flightradar patches executed without exceptions:

```
RESULT Bookmarks without account: OK
RESULT Open data for premium fields: OK
RESULT Open weather radar: OK
RESULT Unlock Business Premium: OK
```

This run caught one real collision in the first draft of the enum-mapper
fingerprint: the structural check also matched Didomi's
`(Ljava/lang/String;)` helpers. The final custom check rejects `Ljava/*`
parameters, and the build then validated cleanly.

## Verification checklist for a build

* `EcfGetSubscriptionTierFingerprint` resolves to exactly one method.
* `EcfGetSubscriptionTierEnumFingerprint` resolves to exactly one method.
* `UserIsFreeFingerprint` and `UserIsPayingFingerprint` each resolve to exactly one
  method and are distinct (`w()` vs `J()`).
* `UserFeaturesConstructorFingerprint` resolves to the 31-parameter constructor of
  the class whose `toString` starts with `UserFeatures(`.
* The four tier fingerprints resolve uniquely.
* Patch the APKM and confirm the UI shows Business features while signed out and
  that no ads appear while signed in.
