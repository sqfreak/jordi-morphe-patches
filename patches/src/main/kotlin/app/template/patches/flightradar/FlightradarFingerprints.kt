package app.template.patches.flightradar

// Derived from rushiranpise/morphe-patches v1.23.0 (GPLv3):
// https://github.com/rushiranpise/morphe-patches/tree/main/patches/src/main/kotlin/app/template/patches/flightradar
// Extended with the login gate fingerprint so the unlock also works without an account.
//
// See docs/flightradar-11.14.0.md for the full 11.12.0 -> 11.14.0 model mapping,
// the meaning of the new UserFeatures fields and the procedure to re-derive these
// anchors on the next version bump.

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
// Flightradar24 Fingerprints — verified against 11.14.0 (versionCode 111400000)
//
// Stability guide:
//   STABLE    — uses only non-obfuscated SDK/app class names → survives R8 reruns
//   OBFUSCATED — references a name that changes on every R8 run; review on update
//
// Update history:
//   11.9.0 → 11.12.0:
//     - Tier mapper: b7f → Lsvg. User class: p5f → Laug.
//     - Login gate: Lsvg.d(UserData)Z.
//   11.12.0 → 11.14.0 (this change):
//     - The account/feature model was refactored and is now R8-obfuscated. The old
//       non-obfuscated model classes are gone:
//         UserData                  -> Lmii;  (success/message/responseCode/userData)
//         UserSessionData           -> Luji;  (legacy session; field d = UserFeatures)
//         UserFeatures (string)     -> Ldki;  (UserFeaturesResponse, String flags)
//         UserFeatures (domain)     -> Lcki;  (plain boolean/int flags, no methods)
//       Note the model was split: Ldki holds the server strings and Lzmi.b(Lymi;)Lmii;
//       converts it into the boolean Lcki consumed by the UI.
//     - Tier mapper: Lsvg; -> Ltji;  (b(Lmii;)String, a(Lmii;)Lgzg;, c(Lmii;)Lj9i;)
//     - User facade: Laug; -> Lsji; implementing interface Lrji;.
//       Tier checks: M=Gold, k=Business, x=Silver, c=Basic.
//       isFreeUser: Lsji.w()Z (interface Lrji.w()).
//       isPayingUser: Lsji.J()Z (inlined, not derived from w()).
//     - UserFeatures no longer has is*Enabled()/get*() methods. The flags are
//       public final boolean/int fields read directly by the UI. They are therefore
//       set from the extension after construction (see FlightradarHelper and
//       UserFeaturesConstructorFingerprint).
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
// remain unique in 11.14.0 (verified: Lsji.M/k/x/c).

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
// Ltji; hosts three static mappers in 11.14.0:
//   b(Lmii;)String  — returns the tier name string
//   a(Lmii;)Lgzg;   — maps the tier string to the tier enum
//   c(Lmii;)Lj9i;   — maps the platform ("android"/…), NOT the tier
//
// The return type of the enum mapper is read at patch time and used directly in
// the sget-object instruction, so the obfuscated enum name (Lgzg; in 11.14.0)
// does not need to be hardcoded here.

// Ltji.b(Lmii;)String
// [STABLE anchors] STATIC|PUBLIC|FINAL + return String + one reference parameter +
// the literal "Basic" used for the logged-out/default tier. "L" matches the single
// obfuscated account type without hardcoding its name.
val EcfGetSubscriptionTierFingerprint = Fingerprint(
    returnType = "Ljava/lang/String;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    parameters = listOf("L"),
    strings = listOf("Basic"),
)

// Ltji.a(Lmii;)Lgzg;
// [STABLE anchors] STATIC|PUBLIC|FINAL + one reference parameter + returns a
// reference type, and its body invokes a STATIC method on the SAME class with the
// SAME parameter list that returns java.lang.String (the tier-string mapper above).
// This excludes the platform mapper c(Lmii;)Lj9i;, which reads fields directly and
// does not call a String-returning mapper on the same class.
val EcfGetSubscriptionTierEnumFingerprint = Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    parameters = listOf("L"),
    custom = { method, _ ->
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
                            reference.parameterTypes.map { it.toString() } ==
                            method.parameterTypes.map { it.toString() }
                    } == true
            } == true
    },
)

// ─── Login gate (isFreeUser / isPayingUser) ───────────────────────────────────
//
// [OBFUSCATED class, STABLE anchors]
// In 11.14.0 the two gates are instance methods on the user repository (Lsji;),
// exposed through the Lrji; interface. Both have the same shape:
//
//   iget-object v1, p0, Lsji;->f Lmii;       (cached account)
//   const/4 v0, 0x1
//   if-eqz v1, ...                           (logged out → early result)
//   invoke-static {v1}, Ltji;->a(Lmii;)Lgzg; (tier enum)
//   iget-byte v1, v1, Lgzg;->b B             (tier rank)
//   if-gt v1, v0, ...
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
        opcode(Opcode.IF_GT),
    ),
    custom = { method, _ ->
        (method.implementation?.instructions?.any { it.opcode == Opcode.XOR_INT_2ADDR } == true) == hasXor
    },
)

// Lsji.w()Z — the "is free user" gate.
val UserIsFreeFingerprint = tierGateFingerprint(hasXor = false)

// Lsji.J()Z — the inverse "is paying user" gate.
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
// In 11.14.0 UserFeatures is a plain Kotlin data holder whose premium flags are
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
// longer exists (UserData is obfuscated to Lmii; and exposes only fields). The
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
