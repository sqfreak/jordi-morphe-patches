package app.template.patches.flightradar

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.template.patches.shared.Constants.FLIGHTRADAR_COMPATIBILITY
import app.template.patches.shared.clearBody
import app.template.patches.shared.ensureRegisters
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

// Flightradar24 keeps bookmarks on its server and signs every bookmark request with the
// account's login token. The provider and the bulk method throw "Token login or url is
// empty" before any request goes out when no account is signed in, and the bookmarks
// tab resolves to an "account needed" state. This patch routes those three throw sites
// to a local store kept by the extension and lets the tab treat a missing account like
// a signed in one. The other client gates (flight panel star, airport panel star) only
// depend on the bookmark limit, which the Unlock Business Premium patch already raises.

private const val BOOKMARKS = "Lapp/template/extension/extension/Fr24Bookmarks;"
private const val GSON = "Lcom/google/gson/Gson;"
private const val FEATURE_DATA = "Lcom/flightradar24free/entity/FeatureData;"
private const val TOKEN_MESSAGE = "Token login or url is empty"
private const val EXTENSION_RESPONSE_CLASS = "com.flightradar24free.entity.BookmarksResponse"

// 11.18.0 moved the bookmark models from the entity package to feature/bookmarks and split
// the endpoint paths into a configured base URL plus a suffix, so these match on the class
// name suffix and the token message instead of the full type and path.

// BookmarksProvider.getBookmarks(): GET /bookmarks?tokenLogin=...
val BookmarksProviderListFingerprint = Fingerprint(
    parameters = emptyList(),
    strings = listOf(TOKEN_MESSAGE),
    custom = { method, _ -> method.returnType.endsWith("/BookmarksResponse;") },
)

// BookmarksProvider.sort(type, sortType): POST /bookmarks/sort
val BookmarksProviderSortFingerprint = Fingerprint(
    returnType = "V",
    parameters = listOf("L", "L"),
    strings = listOf(TOKEN_MESSAGE),
    custom = { method, _ -> method.parameterTypes.first().endsWith("/BookmarkType;") },
)

// BookmarksUseCase.bulkAction(list, continuation): POST /bookmarks/bulk, inlined by R8.
val BookmarksUseCaseBulkFingerprint = Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/util/List;", "L"),
    strings = listOf(TOKEN_MESSAGE),
)

// The bookmarks tab reads the limits of its FeatureData right after the login and anonymous
// account checks: resolveState() reads all three, and in 11.18.0 the flow collector that
// fills the four lists reads Silver and Gold. The defining class check excludes
// FeatureData.getLimitFor. Limit screens outside the tab match too, so the patch only
// keeps matches whose first boolean call is the login check.
val BookmarksTabStateFingerprint = Fingerprint(
    custom = { method, _ -> method.definingClass != FEATURE_DATA },
    filters = listOf(
        methodCall(definingClass = FEATURE_DATA, name = "getLimitSilver"),
        methodCall(definingClass = FEATURE_DATA, name = "getLimitGold"),
    ),
)

val GsonToJsonFingerprint = Fingerprint(
    definingClass = GSON,
    returnType = "Ljava/lang/String;",
    parameters = listOf("Ljava/lang/Object;"),
)

// Gson's fromJson(Reader, Type) overload. 11.16.1 dropped the convenience
// fromJson(Class, String) method that earlier releases exposed, so the extension
// stub wraps the JSON string in a StringReader and passes the Class as the Type.
val GsonFromJsonFingerprint = Fingerprint(
    definingClass = GSON,
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/io/Reader;", "Ljava/lang/reflect/Type;"),
)

val BookmarksToJsonStubFingerprint = Fingerprint(
    definingClass = BOOKMARKS,
    name = "toJson",
)

val BookmarksFromJsonStubFingerprint = Fingerprint(
    definingClass = BOOKMARKS,
    name = "fromJson",
)

val BookmarksResponseClassFingerprint = Fingerprint(
    definingClass = BOOKMARKS,
    strings = listOf(EXTENSION_RESPONSE_CLASS),
)

@Suppress("unused")
val flightradarLocalBookmarksPatch = bytecodePatch(
    name = "Bookmarks without account",
    description = "Stores bookmarks on the device when no Flightradar24 account is signed in, " +
        "so aircraft, flights, airports and locations can be bookmarked without creating an " +
        "account. Flight details for bookmarked aircraft and flights come from the public " +
        "Flightradar24 search endpoint. With an account signed in the server bookmarks are " +
        "used as before.",
    default = true,
) {
    compatibleWith(FLIGHTRADAR_COMPATIBILITY)

    dependsOn(flightradarUnlockBusinessPatch)

    extendWith("extensions/extension.mpe")

    execute {
        FR24ApplicationOnCreateFingerprint.method.addInstructions(
            0,
            "invoke-static {p0}, $BOOKMARKS->init(Ljava/lang/Object;)V",
        )

        // The app's Gson has minified method names, so the extension's stubs are filled in
        // with the names found in this build.
        BookmarksToJsonStubFingerprint.method.apply {
            ensureRegisters(3)
            clearBody()
            addInstructions(
                0,
                """
                check-cast p0, $GSON
                invoke-virtual {p0, p1}, ${GsonToJsonFingerprint.method.descriptor()}
                move-result-object v0
                return-object v0
                """.trimIndent(),
            )
        }
        BookmarksFromJsonStubFingerprint.method.apply {
            val fromJson = GsonFromJsonFingerprint.method
            ensureRegisters(4)
            clearBody()
            addInstructions(
                0,
                """
                new-instance v0, Ljava/io/StringReader;
                invoke-direct {v0, p2}, Ljava/io/StringReader;-><init>(Ljava/lang/String;)V
                check-cast p0, $GSON
                invoke-virtual {p0, v0, p1}, ${fromJson.descriptor()}
                move-result-object v0
                return-object v0
                """.trimIndent(),
            )
        }

        // The response class moved between releases; point the extension at this build's.
        val bookmarksResponse = BookmarksProviderListFingerprint.method.returnType
        BookmarksResponseClassFingerprint.method.apply {
            val index = instructions.indexOfFirst {
                it.opcode == Opcode.CONST_STRING &&
                    ((it as ReferenceInstruction).reference as StringReference).string == EXTENSION_RESPONSE_CLASS
            }
            val register = getInstruction<OneRegisterInstruction>(index).registerA
            val className = bookmarksResponse.removeSurrounding("L", ";").replace('/', '.')
            replaceInstruction(index, "const-string v$register, \"$className\"")
        }

        // GET /bookmarks: the throw site becomes a return of the local list.
        BookmarksProviderListFingerprint.method.replaceTokenThrow(
            """
            invoke-static {p0}, $BOOKMARKS->localList(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v0
            check-cast v0, $bookmarksResponse
            return-object v0
            """.trimIndent(),
        )

        // POST /bookmarks/sort: the throw site stores the sort choice locally.
        BookmarksProviderSortFingerprint.method.replaceTokenThrow(
            """
            invoke-static {p0, p1, p2}, $BOOKMARKS->localSort(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V
            return-void
            """.trimIndent(),
        )

        // POST /bookmarks/bulk: the throw site applies the actions locally and continues
        // with the response exactly where the network path would have continued.
        BookmarksUseCaseBulkFingerprint.method.apply {
            val castIndex = instructions.indexOfFirst {
                it.opcode == Opcode.CHECK_CAST &&
                    ((it as ReferenceInstruction).reference as TypeReference).type == bookmarksResponse
            }
            if (castIndex < 0) throw PatchException("No BookmarksResponse cast in the bulk method")
            val responseRegister = getInstruction<OneRegisterInstruction>(castIndex).registerA
            val resumeInstruction = getInstruction(castIndex + 1)
            val providerClass = BookmarksProviderListFingerprint.method.definingClass
            val providerIndex = instructions.indexOfFirst {
                it.opcode == Opcode.IGET_OBJECT &&
                    ((it as ReferenceInstruction).reference as FieldReference).type == providerClass
            }
            if (providerIndex < 0) throw PatchException("No provider field read in the bulk method")
            val bulkProviderRegister = getInstruction<TwoRegisterInstruction>(providerIndex).registerA
            val listRegister = implementation!!.registerCount - 2
            replaceTokenThrow(
                """
                invoke-static {v$bulkProviderRegister, v$listRegister}, $BOOKMARKS->localBulk(Ljava/lang/Object;Ljava/util/List;)Ljava/lang/Object;
                move-result-object v$responseRegister
                check-cast v$responseRegister, $bookmarksResponse
                goto :local_bookmarks_resume
                """.trimIndent(),
                ExternalLabel("local_bookmarks_resume", resumeInstruction),
            )
        }

        // Bookmarks tab: the first boolean call on the user object is the login check.
        // 11.16.1 reaches the user through an interface (Lk3j;), so the call is an
        // invoke-interface rather than an invoke-virtual. isLoggedIn() on the user facade is
        // the null test of the cached account: iget, if-eqz, return true, return false.
        val facade = classDefBy(UserIsFreeFingerprint.method.definingClass)
        val facadeTypes = facade.interfaces.toSet() + facade.type
        val loginCheckShape = listOf(
            Opcode.IGET_OBJECT, Opcode.IF_EQZ, Opcode.CONST_4, Opcode.RETURN, Opcode.CONST_4, Opcode.RETURN,
        )
        val loginCheckName = facade.methods.singleOrNull { method ->
            method.returnType == "Z" && method.parameterTypes.isEmpty() &&
                method.implementation?.instructions?.map { it.opcode } == loginCheckShape
        }?.name ?: throw PatchException("No unique login check on the user facade")
        val patchedTabMethods = BookmarksTabStateFingerprint.matchAll().map { it.method }.count { method ->
            val index = method.instructions.indexOfFirst {
                (it.opcode == Opcode.INVOKE_VIRTUAL || it.opcode == Opcode.INVOKE_INTERFACE) &&
                    (it as ReferenceInstruction).reference.let { reference ->
                        reference is MethodReference && reference.returnType == "Z" && reference.parameterTypes.isEmpty()
                    }
            }
            val call = method.instructions.getOrNull(index)
                ?.let { (it as ReferenceInstruction).reference as MethodReference }
            if (call == null || call.name != loginCheckName || call.definingClass !in facadeTypes) return@count false
            val register = method.getInstruction<FiveRegisterInstruction>(index).registerC
            method.replaceInstruction(
                index,
                "invoke-static {v$register}, $BOOKMARKS->bookmarksAvailable(Ljava/lang/Object;)Z",
            )
            true
        }
        if (patchedTabMethods == 0) throw PatchException("No login check in the bookmarks tab state method")

        // BookmarksUseCase collects the login state and clears the bookmarks when it turns
        // false. Dropping that branch makes a logged out start load the local store like a
        // login would.
        val useCaseClass = BookmarksUseCaseBulkFingerprint.method.definingClass
        val loginCollectorFingerprint = fingerprint {
            returns("Ljava/lang/Object;")
            parameters("Z", "L")
            custom { method: Method, classDef: ClassDef ->
                classDef.fields.any { it.type == useCaseClass } &&
                    method.implementation?.instructions?.any { it.opcode == Opcode.IF_EQZ } == true
            }
        }
        loginCollectorFingerprint.method.apply {
            val loggedInRegister = implementation!!.registerCount - 2
            val index = instructions.indexOfFirst {
                it.opcode == Opcode.IF_EQZ && (it as OneRegisterInstruction).registerA == loggedInRegister
            }
            if (index < 0) throw PatchException("No logged out branch in the login collector")
            replaceInstruction(index, "nop")
        }
    }
}

private fun Method.descriptor(): String =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

/**
 * Replaces the `throw new Exception("Token login or url is empty")` block of a bookmarks
 * network method with [replacement]. The branch that reaches the block is kept by turning
 * its first instruction into a nop, so no label has to move.
 */
private fun MutableMethod.replaceTokenThrow(replacement: String, vararg labels: ExternalLabel) {
    val messageIndex = instructions.indexOfFirst {
        it.opcode == Opcode.CONST_STRING &&
            ((it as ReferenceInstruction).reference as StringReference).string == TOKEN_MESSAGE
    }
    if (messageIndex < 1) throw PatchException("No token message in $name")
    val newInstanceIndex = messageIndex - 1
    if (getInstruction(newInstanceIndex).opcode != Opcode.NEW_INSTANCE ||
        getInstruction(messageIndex + 1).opcode != Opcode.INVOKE_DIRECT ||
        getInstruction(messageIndex + 2).opcode != Opcode.THROW
    ) {
        throw PatchException("Unexpected throw block layout in $name")
    }
    replaceInstruction(newInstanceIndex, "nop")
    val count = replacement.lines().count { it.isNotBlank() }
    if (labels.isEmpty()) {
        addInstructions(newInstanceIndex + 1, replacement)
    } else {
        addInstructionsWithLabels(newInstanceIndex + 1, replacement, *labels)
    }
    removeInstructions(newInstanceIndex + 1 + count, 3)
}
