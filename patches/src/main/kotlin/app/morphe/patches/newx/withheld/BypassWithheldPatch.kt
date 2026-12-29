package app.morphe.patches.newx.withheld

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.newInstance
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.InstallerType
import app.morphe.patcher.patch.PatchAvailability
import app.morphe.patcher.patch.booleanOption
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val STRING_DESCRIPTOR = "Ljava/lang/String;"
private const val LIST_DESCRIPTOR = "Ljava/util/List;"
private const val OKHTTP_BUILDER_DESCRIPTOR = "Lokhttp3/OkHttpClient\$Builder;"
private const val WITHHELD_BYPASS_DESCRIPTOR = "Lapp/morphe/extension/withheldbypass/WithheldBypass;"
private const val DEFAULT_RELAY_URL = "https://x-relay-withheld.mr-ahmad-96.workers.dev"
private const val DEFAULT_FALLBACK_URL = "https://api.fxtwitter.com"

private const val URL_DESCRIPTOR = "Ljava/net/URL;"
private const val URL_CONNECTION_DESCRIPTOR = "Ljava/net/URLConnection;"
private const val CONFIGURE_BUILDER_METHOD =
    "$WITHHELD_BYPASS_DESCRIPTOR->configureBuilder($OKHTTP_BUILDER_DESCRIPTOR)V"
private const val OPEN_MEDIA_CONNECTION_METHOD =
    "$WITHHELD_BYPASS_DESCRIPTOR->openMediaConnection($URL_DESCRIPTOR)$URL_CONNECTION_DESCRIPTOR"
private const val FILTER_WITHHELD_SCOPE_METHOD =
    "$WITHHELD_BYPASS_DESCRIPTOR->filterWithheldScope($STRING_DESCRIPTOR)$STRING_DESCRIPTOR"
private const val FILTER_WITHHELD_COUNTRIES_METHOD =
    "$WITHHELD_BYPASS_DESCRIPTOR->filterWithheldCountries($LIST_DESCRIPTOR)$LIST_DESCRIPTOR"

private val COMPATIBILITY_NEW_X =
    Compatibility(
        name = "NewX",
        packageName = "com.twitter.android",
        apkFileType = ApkFileType.APKM,
        appIconColor = 0x000000,
        targets = listOf(
            AppTarget(version = "12.45.1-prod.01", minSdk = 29),
            AppTarget(version = "12.46.1-prod.01", minSdk = 29),
            AppTarget(version = "12.47.0-prod.01", minSdk = 29),
            AppTarget(version = "12.48.1-prod.01", minSdk = 29),
            AppTarget(version = "12.54.3-prod.01", minSdk = 29),
        ),
    )

private object OkHttpBuilderBuildFingerprint : Fingerprint(
    definingClass = OKHTTP_BUILDER_DESCRIPTOR,
    name = "build",
    returnType = "Lokhttp3/OkHttpClient;",
    parameters = emptyList(),
)

private object Media3HttpOpenConnectionFingerprint : Fingerprint(
    definingClass = "Landroidx/media3/datasource/",
    returnType = "Ljava/net/HttpURLConnection;",
    filters = listOf(
        methodCall(
            definingClass = URL_DESCRIPTOR,
            name = "openConnection",
            parameters = emptyList(),
            returnType = URL_CONNECTION_DESCRIPTOR,
        ),
    ),
)

private object WithheldFragmentAdapterFingerprint : Fingerprint(
    definingClass = "Lcom/x/android/core/fragment/",
    returnType = "Ljava/lang/Object;",
    filters = listOf(
        string("withheld_scope"),
        string("withheld_in_countries"),
        newInstance("Lcom/x/android/core/fragment/"),
    ),
)

private object TwitterUserWithheldCountriesFingerprint : Fingerprint(
    definingClass = "Lcom/x/thrift/onboarding/task/service/flows/subtasks/thriftjava/TwitterUser;",
    name = "getWithheldInCountries",
    parameters = emptyList(),
)

@Suppress("unused")
val newXBypassWithheldStandalonePatch =
    patch(
        name = "NewX: Bypass withheld restrictions",
        description =
            "Standalone patch to unblock country-withheld posts, timelines, replies, profiles, " +
                "searches, media, and Spaces in NewX via serverless API relay, per-app proxy, " +
                "or fallback API without a system VPN.",
        default = true,
    ) {
        compatibleWith(COMPATIBILITY_NEW_X)
        extendWith("extensions/withheld-bypass/withheld-bypass.mpe")

        availability { installer, _ ->
            when (installer) {
                InstallerType.MOUNT -> PatchAvailability.UNAVAILABLE
                else -> PatchAvailability.ENABLED
            }
        }

        val relayUrl by stringOption(
            key = "relayUrl",
            default = DEFAULT_RELAY_URL,
            title = "API relay URL (default: US Cloudflare Worker)",
            description =
                "Pre-configured US-pinned Cloudflare Worker URL, or replace with your own " +
                    "Cloudflare Workers, Deno Deploy, or AWS Lambda URL (clear to disable).",
        ) {
            val trimmed = it?.trim().orEmpty()
            trimmed.isEmpty() || trimmed.startsWith("http://") || trimmed.startsWith("https://")
        }

        val selectiveRelay by booleanOption(
            key = "selectiveRelay",
            default = true,
            title = "Selective on-demand relay",
            description =
                "Routes normal traffic directly and uses your relay for silent-omission feeds, " +
                    "withheld content, or blocked Spaces.",
        )

        val proxyUrl by stringOption(
            key = "proxyUrl",
            default = "",
            title = "Per-app proxy URL (optional)",
            description = "Optional SOCKS5 or HTTP proxy (e.g. socks5://host:1080 or http://host:8080).",
        ) {
            val trimmed = it?.trim().orEmpty()
            trimmed.isEmpty() ||
                trimmed.startsWith("socks5://") ||
                trimmed.startsWith("socks://") ||
                trimmed.startsWith("http://")
        }

        val fallbackUrl by stringOption(
            key = "fallbackUrl",
            default = DEFAULT_FALLBACK_URL,
            title = "Fallback API URL",
            description = "Zero-config fallback API for withheld tombstones/profiles (clear to disable).",
        ) {
            val trimmed = it?.trim().orEmpty()
            trimmed.isEmpty() || trimmed.startsWith("http://") || trimmed.startsWith("https://")
        }

        val debugLogging by booleanOption(
            key = "debugLogging",
            default = true,
            title = "Export diagnostic logs to Downloads",
            description =
                "Writes redacted GraphQL/relay routing traces to Downloads/withheld_bypass_*.txt " +
                    "and logcat (no tokens, cookies, or post text).",
        )

        execute {
            val configuredRelayUrl = relayUrl?.trim().orEmpty()
            if (configuredRelayUrl != DEFAULT_RELAY_URL) {
                Fingerprint(
                    definingClass = WITHHELD_BYPASS_DESCRIPTOR,
                    name = "defaultRelayUrl",
                ).method.returnEarly(configuredRelayUrl)
            }
            if (selectiveRelay == false) {
                Fingerprint(
                    definingClass = WITHHELD_BYPASS_DESCRIPTOR,
                    name = "defaultSelectiveRelay",
                ).method.returnEarly(false)
            }
            val configuredProxyUrl = proxyUrl?.trim().orEmpty()
            if (configuredProxyUrl.isNotEmpty()) {
                Fingerprint(
                    definingClass = WITHHELD_BYPASS_DESCRIPTOR,
                    name = "defaultProxyUrl",
                ).method.returnEarly(configuredProxyUrl)
            }
            val configuredFallbackUrl = fallbackUrl?.trim().orEmpty()
            if (configuredFallbackUrl != DEFAULT_FALLBACK_URL) {
                Fingerprint(
                    definingClass = WITHHELD_BYPASS_DESCRIPTOR,
                    name = "defaultFallbackUrl",
                ).method.returnEarly(configuredFallbackUrl)
            }
            if (debugLogging == false) {
                Fingerprint(
                    definingClass = WITHHELD_BYPASS_DESCRIPTOR,
                    name = "defaultDebugLogging",
                ).method.returnEarly(false)
            }

            val buildMethod = OkHttpBuilderBuildFingerprint.method
            buildMethod.addInstructions(
                0,
                "invoke-static/range { p0 .. p0 }, $CONFIGURE_BUILDER_METHOD",
            )

            patchMedia3HttpDataSource()
            patchWithheldFragmentConstructors()
            patchOnboardingWithheldCountries()
        }
    }

private fun patchMedia3HttpDataSource() {
    val openMatch = Media3HttpOpenConnectionFingerprint.matchAllOrNull()?.singleOrNull() ?: return
    val callMatch = openMatch.instructionMatches.firstOrNull() ?: return
    val urlRegister =
        (callMatch.instruction as? FiveRegisterInstruction)?.registerC
            ?: (callMatch.instruction as? RegisterRangeInstruction)?.startRegister
            ?: return
    val invokeSmali =
        if (urlRegister <= 15) {
            "invoke-static { v$urlRegister }, $OPEN_MEDIA_CONNECTION_METHOD"
        } else {
            "invoke-static/range { v$urlRegister .. v$urlRegister }, $OPEN_MEDIA_CONNECTION_METHOD"
        }
    openMatch.method.replaceInstruction(callMatch.index, invokeSmali)
}

private fun patchWithheldFragmentConstructors() {
    val adapterMatch = WithheldFragmentAdapterFingerprint.matchAllOrNull()?.singleOrNull() ?: return
    val modelTypes =
        adapterMatch.method.instructions
            .filter { it.opcode == Opcode.NEW_INSTANCE }
            .map { (it as ReferenceInstruction).getReference<TypeReference>()?.type }
            .filter { type -> type != null && type.startsWith("Lcom/x/android/core/fragment/") }
            .distinct()

    for (modelType in modelTypes) {
        if (modelType == null) continue
        val modelClass = mutableClassDefBy(modelType)
        val constructor =
            modelClass.methods.singleOrNull { method ->
                if (method.name != "<init>") return@singleOrNull false
                val params = method.parameterTypes.map(CharSequence::toString)
                params.size == 2 &&
                    params.take(1) == listOf(STRING_DESCRIPTOR) &&
                    params.drop(1).all { param -> param.endsWith("List;") }
            } ?: continue

        constructor.addInstructions(
            0,
            """
                invoke-static/range { p1 .. p1 }, $FILTER_WITHHELD_SCOPE_METHOD
                move-result-object p1
                invoke-static/range { p2 .. p2 }, $FILTER_WITHHELD_COUNTRIES_METHOD
                move-result-object p2
            """.trimIndent(),
        )
    }
}

private fun patchOnboardingWithheldCountries() {
    val getterMatch = TwitterUserWithheldCountriesFingerprint.matchAllOrNull()?.singleOrNull() ?: return
    val method = getterMatch.method
    val instructions = method.instructions
    val returnIndices =
        instructions.mapIndexedNotNull { index, instruction ->
            index.takeIf { instruction.opcode == Opcode.RETURN_OBJECT }
        }
    for (returnIndex in returnIndices.asReversed()) {
        val register = (instructions[returnIndex] as? OneRegisterInstruction)?.registerA ?: continue
        val invokeSmali =
            if (register <= 15) {
                "invoke-static { v$register }, $FILTER_WITHHELD_COUNTRIES_METHOD"
            } else {
                "invoke-static/range { v$register .. v$register }, $FILTER_WITHHELD_COUNTRIES_METHOD"
            }
        method.addInstructions(
            returnIndex,
            """
                $invokeSmali
                move-result-object v$register
            """.trimIndent(),
        )
    }
}
