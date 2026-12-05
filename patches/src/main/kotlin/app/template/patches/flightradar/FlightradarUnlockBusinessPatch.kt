package app.template.patches.flightradar

// Derived from rushiranpise/morphe-patches v1.23.0 (GPLv3):
// https://github.com/rushiranpise/morphe-patches/tree/main/patches/src/main/kotlin/app/template/patches/flightradar
// Extended with the login gate fingerprint so the unlock also works without an account.
//
// 11.16.1 update: the account/feature model is still obfuscated and UserFeatures is a
// plain boolean/int holder. See docs/flightradar-11.16.1.md and the header of
// FlightradarFingerprints.kt before editing.

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.stringOption
import app.template.patches.shared.Constants.FLIGHTRADAR_COMPATIBILITY
import app.template.patches.shared.clearBody
import app.template.patches.shared.ensureRegisters

// ════════════════════════════════════════════════════════════════════════════════
// Strategy (11.16.1)
// ════════════════════════════════════════════════════════════════════════════════
// Flightradar24 enforces subscription state through three independent layers:
//
//   Layer 1 — User repository (Ll3j; implementing Lk3j;): boolean methods such as
//             M()=Gold, k()=Business, c()=Basic, plus the free/paying gates w()/J()
//             that gate in-memory UI state. All are patched to the Business answer.
//
//   Layer 2 — Subscription tier mapper (Lm3j;): static functions that derive the
//             tier string ("Gold"/"Business") and enum from the account object
//             (Le2j;). Called on every login/refresh. Patched to hard-return
//             "Business" and the Business enum constant.
//
//   Layer 3 — UserFeatures (Lu3j;, obfuscated): a plain data holder whose premium
//             flags are public final boolean/int fields. There are no methods to
//             patch, so the primary constructor is hooked and the extension
//             overwrites the fields with premium values. This covers both the
//             server-derived object and the default object used while logged out.
//
// Additionally:
//   • FR24Application.onCreate() receives an init() call so the extension helper
//     can install its signature-spoof hook before the app registers anything.
//   • ClickhandlerExtendedFlightInfo getters for EMS/squawk/airspace/vspeed are
//     redirected through FlightradarHelper.getAvailability() which grants access
//     even when the server marks individual fields unavailable.
//
// Historical note: 11.12.0 used the non-obfuscated UserData/UserSessionData/
// UserFeatures classes and patched UserFeatures.is*Enabled() methods directly. From
// 11.14.0 the model is split into UserFeaturesResponse (server strings) and
// UserFeatures (booleans) and both are obfuscated. See the docs file for the full
// mapping and re-derivation guide.
// ════════════════════════════════════════════════════════════════════════════════

private const val HELPER = "Lapp/template/extension/extension/FlightradarHelper;"

@Suppress("unused")
val flightradarUnlockBusinessPatch = bytecodePatch(
    name = "Unlock Business Premium",
    description = "Unlocks Business-tier features in Flightradar24: ad-free experience, " +
        "weather layers, ATC routes, 3D view, flight history playback, unlimited saved locations " +
        "and the country of registration. Works with or without a Flightradar24 account. " +
        "Serial number and aircraft age stay locked because the server never sends them to " +
        "non-subscribers.",
    default = true,
) {
    compatibleWith(FLIGHTRADAR_COMPATIBILITY)

    extendWith("extensions/extension.mpe")

    val mapsApiKey by stringOption(
        key = "mapsApiKey",
        default = null,
        title = "Google Maps API key",
        description = "Optional. A Google Maps Android API key to inject into the app manifest " +
            "if the map stays blank after patching. Leave empty to keep the original key.",
        required = false,
    )

    execute {
        // ── Layer 0: login gates ──────────────────────────────────────────────
        // w() returns true for free tiers and for a logged-out (null) account;
        // J() is its inverse. Both short-circuit on a null account before the tier
        // mapper is consulted, so patch both. String/tier checks alone are not
        // enough for logged-out users.
        UserIsFreeFingerprint.method.apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x0\nreturn v0")
        }
        UserIsPayingFingerprint.method.apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x1\nreturn v0")
        }

        // ── Optional Google Maps API key override ────────────────────────────
        mapsApiKey?.trim()?.takeIf { it.isNotEmpty() }?.let { key ->
            HelperMapsApiKeyFingerprint.method.apply {
                clearBody()
                addInstructions(0, "const-string v0, \"$key\"\nreturn-object v0")
            }
        }

        // ── Layer 1: user tier checks ─────────────────────────────────────────
        // Gold and Business → true; Silver and Basic → false (Gold wins).
        UserIsGoldFingerprint.method.apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x1\nreturn v0")
        }
        UserIsBusinessFingerprint.method.apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x1\nreturn v0")
        }
        UserIsSilverFingerprint.method.apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x0\nreturn v0")
        }
        UserIsBasicFingerprint.method.apply {
            clearBody()
            addInstructions(0, "const/4 v0, 0x0\nreturn v0")
        }

        // ── Layer 2: subscription tier mapper ────────────────────────────────
        // Force the tier string to "Business" and the tier enum to the Business
        // constant. The enum type is read from the matched method at patch time
        // (Lhhh; in 11.16.1) and field 'h' is Business (d=UNKNOWN, e=Basic,
        // f=Silver, g=Gold, h=Business, i=Contributor).
        // Resolve the enum mapper before the string mapper is rewritten: its
        // fingerprint verifies that the String mapper it delegates to still
        // contains the "Basic" literal, and the string mapper is patched below.
        val tierEnumMethod = EcfGetSubscriptionTierEnumFingerprint.method
        EcfGetSubscriptionTierFingerprint.method.apply {
            clearBody()
            addInstructions(0, "const-string v0, \"Business\"\nreturn-object v0")
        }
        tierEnumMethod.apply {
            clearBody()
            val enumType = returnType
            addInstructions(0, "sget-object v0, $enumType->h:$enumType\nreturn-object v0")
        }

        // ── Layer 3: feature flags ────────────────────────────────────────────
        // UserFeatures is a plain data holder in 11.16.1. Hook its primary
        // constructor and let the extension set the boolean/int flags. The
        // extension also keeps adverts disabled. This covers both the
        // server-deserialized object and the default object returned while
        // logged out (Ll3j.p() constructs it through the same constructor).
        UserFeaturesConstructorFingerprint.method.apply {
            val lastIdx = instructions.indexOfLast {
                it.opcode.name.startsWith("return-void")
            }
            if (lastIdx >= 0) {
                addInstructions(
                    lastIdx,
                    """
                    sput-object p0, ${HELPER}->tempFeatures:Ljava/lang/Object;
                    invoke-static {}, ${HELPER}->mockUserFeaturesFromTemp()V
                    """.trimIndent(),
                )
            }
        }

        // ── Bootstrap: signature spoof init ──────────────────────────────────
        // Inject before any app code in FR24Application.onCreate() so the helper
        // can install its PackageManager intercept ahead of billing / signature checks.
        FR24ApplicationOnCreateFingerprint.method.addInstructions(
            0,
            "invoke-static {}, ${HELPER}->init()V",
        )

        // ── ClickhandlerExtendedFlightInfo getters ────────────────────────────
        // EMS data — clean up / grant access via extension
        ClickhandlerEmsFingerprint.method.apply {
            clearBody()
            addInstructions(
                0,
                """
                iget-object v0, p0, Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;->ems:Lcom/flightradar24free/models/entity/EmsData;
                invoke-static {v0}, ${HELPER}->cleanupEmsData(Ljava/lang/Object;)V
                return-object v0
                """.trimIndent(),
            )
        }

        // Squawk availability — return true when squawk string is non-null/non-empty
        ClickhandlerSquawkFingerprint.method.apply {
            ensureRegisters(3)
            clearBody()
            addInstructions(
                0,
                """
                iget-object v0, p0, Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;->squawkAvailability:Ljava/lang/Boolean;
                iget-object v1, p0, Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;->squawk:Ljava/lang/String;
                invoke-static {v0, v1}, ${HELPER}->getAvailability(Ljava/lang/Boolean;Ljava/lang/Object;)Ljava/lang/Boolean;
                move-result-object v0
                return-object v0
                """.trimIndent(),
            )
        }

        // Vspeed availability
        ClickhandlerVspeedFingerprint.method.apply {
            ensureRegisters(3)
            clearBody()
            addInstructions(
                0,
                """
                iget-object v0, p0, Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;->vspeedAvailability:Ljava/lang/Boolean;
                iget-object v1, p0, Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;->vspeed:Ljava/lang/Integer;
                invoke-static {v0, v1}, ${HELPER}->getAvailability(Ljava/lang/Boolean;Ljava/lang/Object;)Ljava/lang/Boolean;
                move-result-object v0
                return-object v0
                """.trimIndent(),
            )
        }

        // Airspace availability
        ClickhandlerAirspaceFingerprint.method.apply {
            ensureRegisters(3)
            clearBody()
            addInstructions(
                0,
                """
                iget-object v0, p0, Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;->airspaceAvailability:Ljava/lang/Boolean;
                iget-object v1, p0, Lcom/flightradar24free/models/clickhandler/ClickhandlerExtendedFlightInfo;->airspace:Ljava/lang/String;
                invoke-static {v0, v1}, ${HELPER}->getAvailability(Ljava/lang/Boolean;Ljava/lang/Object;)Ljava/lang/Boolean;
                move-result-object v0
                return-object v0
                """.trimIndent(),
            )
        }
    }
}
