package app.template.patches.flightradar

// Derived from rushiranpise/morphe-patches v1.23.0 (GPLv3):
// https://github.com/rushiranpise/morphe-patches/tree/main/patches/src/main/kotlin/app/template/patches/flightradar
// Extended with the login gate fingerprint so the unlock also works without an account.
//
// See docs/flightradar-11.18.0.md for the full 11.16.1 -> 11.18.0 model mapping,
// the UserFeatures field map and the procedure to re-derive these anchors on the
// next version bump.

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

// ════════════════════════════════════════════════════════════════════════════════
// Flightradar24 Fingerprints — verified against 11.18.0 (versionCode 111800000)
//
// Stability guide:
//   STABLE    — uses only non-obfuscated SDK/app class names → survives R8 reruns
//   OBFUSCATED — references a name that changes on every R8 run; review on update
//
// Update history:
//   11.9.0 → 11.12.0:
//     - Tier mapper: b7f → Lsvg. User class: p5f → Laug.
//     - Login gate: Lsvg.d(UserData)Z.
//   11.12.0 → 11.14.0:
//     - The account/feature model was refactored and is now R8-obfuscated. The old
//       non-obfuscated model classes are gone.
//     - Tier mapper: Lsvg; -> Ltji;. User facade: Laug; -> Lsji;.
//     - UserFeatures became a plain boolean/int holder; the primary constructor is
//       hooked and the extension overwrites the fields by reflection.
//   11.14.0 → 11.16.1:
//     - Class names moved again but the structure did not:
//         account wrapper        Lmii;  -> Le2j;  (User)
//         account data           Luji;  -> Ln3j;  (UserData)
//         UserFeaturesResponse   Ldki;  -> Lv3j;
//         UserFeatures           Lcki;  -> Lu3j;  (still 31 fields a..E, same order)
//         tier mapper            Ltji;  -> Lm3j;  (b=String, a=enum, c=platform)
//         user facade            Lsji;  -> Ll3j;  (M/k/x/c tiers, w/J gates)
//         tier enum              Lgzg;  -> Lhhh;  (Business is still field h)
//   11.16.1 → 11.18.0 (this change):
//     - Class names moved again; the method names and structure are unchanged:
//         account wrapper        Le2j;  -> Lpej;  (User)
//         account data           Ln3j;  -> Lxfj;  (UserData)
//         UserFeaturesResponse   Lv3j;  -> Lfgj;
//         UserFeatures           Lu3j;  -> Legj;  (still 31 fields a..E, same order)
//         tier mapper            Lm3j;  -> Lwfj;  (b=String, a=enum, c=platform)
//         user facade            Ll3j;  -> Lvfj;  (M/k/x/c tiers, w/J gates)
//         tier enum              Lhhh;  -> Lpsh;  (fields shifted: Business is now i)
//     - Bookmarks models moved from com.flightradar24free.entity to
//       com.flightradar24free.feature.bookmarks.data/usecase, and the provider
//       appends /sort and /bulk to the base /bookmarks URL (fingerprints updated).
//     - The free/paying gates now compare with IF_LE instead of IF_GT (the rank
//       test was flipped in this release). w() is still the free gate (no xor),
//       J() still the paying gate (ends in xor-int/2addr).
//     - The enum-mapper fingerprint now also requires the same-class String mapper
//       it delegates to to contain the "Basic" literal. Without that, AndroidX's
//       PreferenceManager helper (a(Context)SharedPreferences calling a(Context)String)
//       matched the structural shape too.
//
// ════════════════════════════════════════════════════════════════════════════════

// ─── Subscription tier checks (user repository) ───────────────────────────────
//
// [OBFUSCATED class, STABLE anchors]
// One no-arg PUBLIC FINAL instance method per tier compares the tier string field
// against a literal:
//
//   const-string v0, "Business"
//   invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
//   return v0
//
// Anchors: strings=[TierName] + returnType=Z + PUBLIC FINAL + no parameters. These
// remain unique in 11.18.0 (verified: Lvfj.M/k/x/c).

// M()Z — tier string == "Gold"
val UserIsGoldFingerprint = Fingerprint(
    returnType = "Z",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    parameters = emptyList(),
    strings = listOf("Gold"),
)

// k()Z — tier string == "Business"
val UserIsBusinessFingerprint = Fingerprint(
    returnType = "Z",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    parameters = emptyList(),
    strings = listOf("Business"),
)

// x()Z — tier string == "Silver" (patched false → Gold check takes precedence)
val UserIsSilverFingerprint = Fingerprint(
    returnType = "Z",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    parameters = emptyList(),
    strings = listOf("Silver"),
)

// c()Z — tier string == "Basic" (patched false — Basic = unauthenticated/free)
val UserIsBasicFingerprint = Fingerprint(
    returnType = "Z",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    parameters = emptyList(),
    strings = listOf("Basic"),
)

// ─── Subscription tier mapper ─────────────────────────────────────────────────
//
// [OBFUSCATED class, STABLE anchors]
// Lwfj; hosts three static mappers in 11.18.0:
//   b(Lpej;)String  — returns the tier name string
//   a(Lpej;)Lpsh;   — maps the tier string to the tier enum
//   c(Lpej;)Lw5j;   — maps the platform ("android"/…), NOT the tier
//
// The return type of the enum mapper is read at patch time and used directly in
// the sget-object instruction, so the obfuscated enum name (Lpsh; in 11.18.0)
// does not need to be hardcoded here.

// Lwfj.b(Lpej;)String
// [STABLE anchors] STATIC|PUBLIC|FINAL + return String + one reference parameter +
// the literal "Basic" used for the logged-out/default tier. "L" matches the single
// obfuscated account type without hardcoding its name.
val EcfGetSubscriptionTierFingerprint = Fingerprint(
    returnType = "Ljava/lang/String;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    parameters = listOf("L"),
    strings = listOf("Basic"),
)

// Lwfj.a(Lpej;)Lpsh;
// [STABLE anchors] STATIC|PUBLIC|FINAL + one reference parameter + returns a
// reference type, and its body invokes a STATIC method on the SAME class with the
// SAME parameter list that returns java.lang.String (the tier-string mapper above)
// and contains the "Basic" literal. This excludes the platform mapper c(Lpej;)Lw5j;
// (it reads fields directly) and AndroidX's PreferenceManager helper
// (a(Context)SharedPreferences, whose String helper has no "Basic" literal).
val EcfGetSubscriptionTierEnumFingerprint = Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    parameters = listOf("L"),
    custom = { method, classDef ->
        val parameterTypes = method.parameterTypes.map { it.toString() }
        // Only app/account classes qualify. Excluding JDK types avoids matching SDK
        // helpers that call a same-class static String conversion (for example
        // Didomi's CharSequence/Spanned helpers).
        method.parameterTypes.singleOrNull()?.toString()?.startsWith("Ljava/") == false &&
            method.returnType != "Ljava/lang/String;" &&
            method.returnType.startsWith("L") &&
            method.implementation?.instructions?.any { instruction ->
                instruction.opcode == Opcode.INVOKE_STATIC &&
                    (instruction as? ReferenceInstruction)?.reference?.let { reference ->
                        reference is MethodReference &&
                            reference.definingClass == method.definingClass &&
                            reference.returnType == "Ljava/lang/String;" &&
                            reference.parameterTypes.map { it.toString() } == parameterTypes &&
                            classDef.methods.any { candidate ->
                                candidate.name == reference.name &&
                                    candidate.returnType == "Ljava/lang/String;" &&
                                    candidate.parameterTypes.map { it.toString() } == parameterTypes &&
                                    candidate.implementation?.instructions?.any { inner ->
                                        inner.opcode == Opcode.CONST_STRING &&
                                            (inner as? ReferenceInstruction)?.reference?.let { ref ->
                                                ref is StringReference && ref.string == "Basic"
                                            } == true
                                    } == true
                            }
                    } == true
            } == true
    },
)

// ─── Login gate (isFreeUser / isPayingUser) ───────────────────────────────────
//
// [OBFUSCATED class, STABLE anchors]
// In 11.18.0 the two gates are instance methods on the user repository (Lvfj;),
// reached through the user interface (Lufj;). Both have the same shape:
//
//   iget-object v1, p0, Lvfj;->f Lpej;       (cached account)
//   const/4 v0, 0x1
//   if-eqz v1, ...                           (logged out → early result)
//   invoke-static {v1}, Lwfj;->a(Lpej;)Lpsh; (tier enum)
//   iget-byte v1, v1, Lpsh;->c B             (tier rank)
//   if-le v1, v0, ...                        (flipped GT → LE in 11.16.1)
//   ...
//
// w()Z returns true for the free tiers (and for a null account), and J()Z is its
// inverse. J() is inlined: it ends in xor-int/2addr, which distinguishes it from
// w(). Both must be patched for a complete logged-out unlock because both short
// circuit on a null account before consulting the patched tier mapper.
private fun tierGateFingerprint(hasXor: Boolean) = Fingerprint(
    returnType = "Z",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    parameters = emptyList(),
    filters = listOf(
        opcode(Opcode.IF_EQZ),
        methodCall(parameters = listOf("L"), returnType = "L"),
        fieldAccess(opcode = Opcode.IGET_BYTE, type = "B"),
        opcode(Opcode.IF_LE),
    ),
    custom = { method, _ ->
        (method.implementation?.instructions?.any { it.opcode == Opcode.XOR_INT_2ADDR } == true) == hasXor
    },
)

// Lvfj.w()Z — the "is free user" gate.
val UserIsFreeFingerprint = tierGateFingerprint(hasXor = false)

// Lvfj.J()Z — the inverse "is paying user" gate.
val UserIsPayingFingerprint = tierGateFingerprint(hasXor = true)

// ─── Application bootstrap ────────────────────────────────────────────────────

// [STABLE] Non-obfuscated class and method name.
val FR24ApplicationOnCreateFingerprint = Fingerprint(
    definingClass = "Lcom/flightradar24free/FR24Application;",
    name = "onCreate",
    returnType = "V",
)

// ─── UserFeatures (domain model) ──────────────────────────────────────────────
//
// [OBFUSCATED class, STABLE anchors]
// In 11.18.0 UserFeatures (Legj;) is a plain Kotlin data holder whose premium flags are
// public final boolean/int fields (R8 names them a..E). There are no is*Enabled()
// or get*() methods to patch anymore, so the patch hooks the primary constructor
// instead and lets the extension overwrite the freshly assigned final fields by
// reflection. The primary constructor has 31 primitive parameters and every other
// constructor delegates to it, which covers both server-derived features and the
// default instance returned by the repository for a logged-out user.
//
// The class is located through its Kotlin-generated toString prefix
// "UserFeatures(isMapInfoAircraftFull=", which is a string literal in the code and
// therefore survives R8 renaming of the class and fields.
val UserFeaturesConstructorFingerprint = Fingerprint(
    name = "<init>",
    returnType = "V",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.CONSTRUCTOR),
    custom = { method, classDef ->
        method.parameterTypes.size == 31 &&
            classDef.methods.any { candidate ->
                candidate.name == "toString" &&
                    candidate.implementation?.instructions?.any { instruction ->
                        instruction.opcode == Opcode.CONST_STRING &&
                            (instruction as? ReferenceInstruction)?.reference?.let { reference ->
                                reference is StringReference && reference.string.startsWith("UserFeatures(")
                            } == true
                    } == true
            }
    },
)

// ─── UserData / session ────────────────────────────────────────────────────────
//
// 11.12.0 hooked UserData.getUserData() to mock the session fields. That method no
// longer exists (UserData is obfuscated to Lxfj; and exposes only fields). The
// tier and feature values are now handled by the tier mapper patches and the
// UserFeatures constructor hook above, so no session hook is required.

// ─── ClickhandlerExtendedFlightInfo — all stable ──────────────────────────────

val ClickhandlerEmsFingerprint = Fingerprint(
    definingClass = "Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;",
    name = "getEms",
    returnType = "Lcom/flightradar24free/models/entity/EmsData;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
)

val ClickhandlerSquawkFingerprint = Fingerprint(
    definingClass = "Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;",
    name = "getSquawkAvailability",
    returnType = "Ljava/lang/Boolean;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
)

val ClickhandlerAirspaceFingerprint = Fingerprint(
    definingClass = "Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;",
    name = "getAirspaceAvailability",
    returnType = "Ljava/lang/Boolean;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
)

val ClickhandlerVspeedFingerprint = Fingerprint(
    definingClass = "Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;",
    name = "getVspeedAvailability",
    returnType = "Ljava/lang/Boolean;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
)

// Extension helper method replaced with a constant when the mapsApiKey option is set.
val HelperMapsApiKeyFingerprint = Fingerprint(
    definingClass = "Lapp/template/extension/extension/FlightradarHelper;",
    name = "getMapsApiKey",
    returnType = "Ljava/lang/String;",
)
