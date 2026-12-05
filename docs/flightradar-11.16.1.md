# Flightradar24 11.16.1 compatibility notes

This document records why the Flightradar24 patches changed for **11.16.1**
(`versionCode 111610000`, package `com.flightradar24free`, APKM bundle) and how to
re-derive the anchors the next time Flightradar24 ships a version.

The repository now targets **11.16.1 only**. The previous target was 11.14.0; the
project has always pinned a single version at a time. The 11.12.0 → 11.14.0 notes
remain in `docs/flightradar-11.14.0.md`.

## Short version

* Open data, open weather and bookmarks still match after small anchor updates.
* “Unlock Business Premium” needed no behavioural change: every class was renamed
  by R8 but the shape of the account / feature model is the same.
* The free/paying gates `w()`/`J()` now compare the tier rank with `IF_LE`
  instead of `IF_GT`. The gate fingerprint was updated.
* The tier-enum fingerprint now also requires the String mapper it delegates to
  to contain the `"Basic"` literal. Without that, AndroidX's
  `PreferenceManager` helper (a `(Context)SharedPreferences` method calling a
  same-class `(Context)String` method) matched the structural shape too.
* Bookmarks: Gson dropped its `fromJson(Class, String)` convenience overload in
  this release. The stub now wraps the JSON in a `StringReader` and calls
  `fromJson(Reader, Type)`. The bookmarks-tab state method gained parameters and
  reads the user through an interface, so its fingerprint and the login-check
  instruction match were generalised.

## APK identity

| | 11.14.0 | 11.16.1 |
|---|---|---|
| versionCode | 111400000 | 111610000 |
| base APK | `base.apk` in APKM | `base.apk` in APKM |
| dex files | classes.dex … classes4.dex | classes.dex … classes4.dex |

`patches/src/main/kotlin/app/template/patches/shared/Constants.kt` carries the
versionCode map.

## Account model mapping (11.14.0 → 11.16.1)

All names on the right are **R8 output** and can change on any build. Do not treat
them as stable API; re-derive them with the procedure at the end of this file.

| Purpose | 11.14.0 | 11.16.1 |
|---|---|---|
| Account wrapper (`success`, `message`, `responseCode`, `userData`) | `Lmii;` | `Le2j;` (`User`) |
| Legacy session / account data | `Luji;` | `Ln3j;` (`UserData`) |
| Feature strings from the server | `Ldki;` (`UserFeaturesResponse`) | `Lv3j;` |
| Feature flags consumed by the UI | `Lcki;` (`UserFeatures`) | `Lu3j;` |
| Tier mapper | `Ltji;` | `Lm3j;` |
| User facade / repository | `Lsji;` (interface `Lrji;`) | `Ll3j;` (interface `Lk3j;`) |
| Tier enum | `Lgzg;` | `Lhhh;` |

The string→boolean conversion still happens in a separate class (`Lzmi.b(Lymi;)Lmii;`
in 11.14.0). 11.16.1 uses `Le7j.b(Ld7j;)Le2j;` as the cache deserializer and
`Le7j.a(Z)Ljava/lang/String;` for the string conversion; no fingerprint depends on
those names.

### Tier and gate methods (11.16.1, `Ll3j;` / interface `Lk3j;`)

| Semantic | Method |
|---|---|
| `isGold` | `Ll3j.M()Z` |
| `isBusiness` | `Ll3j.k()Z` |
| `isSilver` | `Ll3j.x()Z` |
| `isBasic` | `Ll3j.c()Z` |
| `isFreeUser` (null account → true) | `Ll3j.w()Z` |
| `isPayingUser` (inverse, inlined) | `Ll3j.J()Z` |
| feature object accessor | `Ll3j.p()Lu3j;` |
| tier string | `Lm3j.b(Le2j;)Ljava/lang/String;` |
| tier enum | `Lm3j.a(Le2j;)Lhhh;` |
| platform (not tier) | `Lm3j.c(Le2j;)Lsti;` |

`Lhhh;` constants are `d=UNKNOWN`, `e=Basic` (rank `b`=1), `f=Silver` (2),
`g=Gold` (3), `h=Business` (4), `i=Contributor` (5). **Business is still field `h`**,
so the patch can keep emitting `sget-object ..., Lhhh;->h:Lhhh;`.

`w()` and `J()` both short-circuit on a null account *before* calling the tier
mapper, so both gates must be patched for logged-out users. The rank test is now
`if-le` (11.14.0 used `if-gt`); `J()` is still distinguishable from `w()` because
`J()` ends in `xor-int/2addr`.

## UserFeatures field map (11.16.1, `Lu3j;`)

The field order matches the 31-parameter primary constructor and is **unchanged**
from 11.14.0 (verified from the generated `toString`). The extension sets:

* all booleans to `true`, except `e` (adverts) to `false`;
* the ints to the same limits the previous extension used.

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

## Fingerprint changes (11.14.0 → 11.16.1)

File: `patches/src/main/kotlin/app/template/patches/flightradar/FlightradarFingerprints.kt`

| Fingerprint | Change |
|---|---|
| `UserIsGold/Business/Silver/BasicFingerprint` | unchanged filters; now match `Ll3j.M/k/x/c` |
| `EcfGetSubscriptionTierFingerprint` | unchanged filters; now matches `Lm3j.b(Le2j;)String` |
| `EcfGetSubscriptionTierEnumFingerprint` | custom check now also requires the same-class String mapper to contain `"Basic"` (avoids the AndroidX PreferenceManager collision); matches `Lm3j.a(Le2j;)Lhhh;` |
| `UserIsFreeFingerprint` / `UserIsPayingFingerprint` | `tierGateFingerprint` opcode changed from `IF_GT` to `IF_LE`; still match `Ll3j.w()` / `Ll3j.J()` |
| `UserFeaturesConstructorFingerprint` | unchanged; matches the 31-parameter `Lu3j` constructor |
| Open-data, clickhandler, weather and Gson fingerprints | see below |

File: `patches/src/main/kotlin/app/template/patches/flightradar/FlightradarLocalBookmarksPatch.kt`

| Fingerprint | Change |
|---|---|
| `GsonFromJsonFingerprint` | now `(Ljava/io/Reader;Ljava/lang/reflect/Type;)Ljava/lang/Object;`; the `(Class, String)` overload no longer exists |
| `BookmarksTabStateFingerprint` | dropped `parameters = emptyList()` and added `custom { definingClass != FeatureData }`; the method gained four parameters. The three limit calls still appear in Silver → Gold → Business order |
| bookmarks-tab login check | the first Boolean no-arg call is now `invoke-interface` (`Lk3j;->H()Z`), not `invoke-virtual`; the patch accepts both opcodes |
| `BookmarksProviderList/Sort`, `BookmarksUseCaseBulk`, `GsonToJson` | unchanged; now match `Ldj2.a/b`, `Lhl2.f` and Gson `j(Object)String` |

## Other patches on 11.16.1

Verified still matching; no edits were needed beyond the anchors above:

* **Open data** – `ClickhandlerData.<init>` still has the same six parameter types;
  `ClickhandlerAircraftInfo`, `ClickhandlerExtendedFlightInfo` and `EmsData` fields
  are unchanged.
* **Open weather** – the three `UrlTileProvider` subclasses remain; the weather one
  (`Lilb`) still uses the 256-pixel literal and has `a(III)URL`; the `prefWx*` auth
  parser is `Ldoj.f(SharedPreferences, String)Z`.
* **Bookmarks** – `/bookmarks`, `/bookmarks/sort` and `/bookmarks/bulk` network
  methods, the throw-block layout, the `FeatureData.getLimit*` methods and the
  Gson `toJson` method are unchanged. The continuation class was renamed, which no
  fingerprint depends on.
* **Bypass private DNS** – unaffected.

The Flightradar patches depend on `flightradarUnlockBusinessPatch`, so they only run
when that patch resolves.

## Re-deriving the model on the next version bump

1. Extract `classes*.dex` from `base.apk` inside the APKM.
2. Find the feature model by the Kotlin `toString` literals: search constant strings
   for `UserFeatures(`, `UserFeaturesResponse(`, `User(success=`, `UserData(idUser=`.
   The class containing `UserFeatures(` is the boolean domain model.
3. Dump the model's `toString` and primary constructor. The constructor parameter
   order matches the field order; pair it with the `toString` labels to rebuild the
   boolean/int map.
4. Find the tier mapper: a `public static final` method with one reference parameter
   returning `String`, containing the literal `"Basic"`. The enum mapper is the
   `public static final` method with the same parameter list whose return type is an
   enum and which invokes that String mapper on the same class. Do **not** patch the
   platform mapper (it returns a different enum and does not call the String mapper).
5. Find the free/paying gates: `public final Z ()Z` methods containing `IF_EQZ`, a
   static tier-enum call, `IGET_BYTE` of the tier rank and a rank comparison
   (`IF_LE` in 11.16.1, `IF_GT` in 11.14.0). The one with `xor-int/2addr` is the
   paying gate; the one without is the free gate.
6. Find the tier checks by searching for `public final Z ()Z` methods containing the
   literals `"Gold"`, `"Business"`, `"Silver"`, `"Basic"`.
7. Inspect `com.google.gson.Gson`: the extension needs a `(Reader, Type)` `fromJson`
   and an `(Object)String` `toJson`. R8 removes unused overloads, so the exact set of
   methods changes between releases.
8. Re-check whether the `UserFeatures` primary constructor parameter count or field
   order changed; update `mockBooleanUserFeatures` in
   `extensions/.../FlightradarHelper.java` if it did.

Useful ad-hoc technique: parse each DEX with `androguard` (Python) and print
`method.get_access_flags_string()`, `method.get_descriptor()`, and the instruction
outputs (`ins.get_name()`, `ins.get_output()`). The `toString` literals and the
constructor/field order are the most reliable anchors because they survive R8
renaming.

## Verification performed

On 2026-12-04 the patch set was compiled with `./gradlew buildAndroid` and the
resulting `patches-1.0.0.mpp` was applied to the 11.16.1 `base.apk` from the APKM
with `PatcherConfig(validate = true)` (which requires every fingerprint to match at
most one method). All four Flightradar patches executed without exceptions:

```
PATCH RESULT: Bookmarks without account exception=null
PATCH RESULT: Open data for premium fields exception=null
PATCH RESULT: Open weather radar exception=null
PATCH RESULT: Unlock Business Premium exception=null
```

16 classes were rewritten (`Changed 16 of 45074 classes to mutable`) and the patched
DEX was checked for the expected edits: the gates return constants, `Lm3j.a` returns
`Lhhh;->h`, the `Lu3j` constructor carries the `tempFeatures` hook, `FR24Application.onCreate`
calls the three extension `init()` methods, the clickhandler getters are redirected,
and the weather/bookmarks stubs call the extension.

This run caught one ordering bug in the first draft of this change: the enum-mapper
fingerprint requires the String mapper it delegates to to still contain `"Basic"`,
but the patch rewrote that mapper first. The fix resolves `tierEnumMethod` before the
String mapper is cleared.

## Verification checklist for a build

* `EcfGetSubscriptionTierFingerprint` resolves to exactly one method.
* `EcfGetSubscriptionTierEnumFingerprint` resolves to exactly one method.
* `UserIsFreeFingerprint` and `UserIsPayingFingerprint` each resolve to exactly one
  method and are distinct (`w()` vs `J()`).
* `UserFeaturesConstructorFingerprint` resolves to the 31-parameter constructor of
  the class whose `toString` starts with `UserFeatures(`.
* The four tier fingerprints resolve uniquely.
* `BookmarksTabStateFingerprint` resolves uniquely and is not `FeatureData.getLimitFor`.
* Patch the APKM and confirm the UI shows Business features while signed out and
  that no ads appear while signed in.
