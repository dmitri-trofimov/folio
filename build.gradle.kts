import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.ktlint) apply false
}

val forbiddenPermissions = setOf(
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.ACCESS_WIFI_STATE",
    "com.android.vending.BILLING",
    "com.google.android.gms.permission.AD_ID",
    "android.permission.ACCESS_ADSERVICES_AD_ID",
    "android.permission.ACCESS_ADSERVICES_ATTRIBUTION",
    "com.google.android.c2dm.permission.RECEIVE",
)

tasks.register("checkSpecAndInvariants") {
    group = "verification"
    description = "Checks SPEC.md hygiene, offline permission/dependency boundary, EN/RU localization parity, and Compose UI/token rules."

    val repoRoot = layout.projectDirectory.asFile
    doLast {
        val violations = mutableListOf<String>()

        val specFile = File(repoRoot, "SPEC.md")
        val sourceRoots = listOf(
            File(repoRoot, "app/src/main"),
            File(repoRoot, "core/domain/src/main"),
            File(repoRoot, "core/parser/src/main"),
            File(repoRoot, "core/data/src/main"),
        )
        val kotlinFiles = sourceRoots.flatMap { dir ->
            if (dir.exists()) {
                dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
            } else {
                emptyList()
            }
        }

        // 1. SPEC.md hygiene: must exist, no roadmap/planned headings, no leaked internal type names
        if (!specFile.exists()) {
            violations.add("SPEC.md is missing at repository root.")
        } else {
            val specText = specFile.readText()
            val forbiddenHeadingRegex = Regex(
                """(?im)^#+\s.*(?:roadmap|backlog|planned|not yet implemented|future work|todo|implementation plan|phased delivery|milestone)\b""",
            )
            forbiddenHeadingRegex.findAll(specText).forEach { match ->
                val line = 1 + specText.substring(0, match.range.first).count { it == '\n' }
                violations.add("SPEC.md:$line contains a forbidden roadmap/planned heading: ${match.value.trim()}")
            }

            val topLevelTypeRegex = Regex(
                """(?m)^(?:(?:public|internal|open|abstract|sealed|data|enum|annotation|value)\s+)*(?:class|object|interface|typealias)\s+([A-Z][A-Za-z0-9_]+)""",
            )
            val internalTypes = kotlinFiles.flatMap { file ->
                topLevelTypeRegex.findAll(file.readText()).map { it.groupValues[1] }.toList()
            }.distinct()

            internalTypes.forEach { typeName ->
                val typeUsageRegex = Regex("""\b${Regex.escape(typeName)}\b""")
                typeUsageRegex.findAll(specText).forEach { match ->
                    val line = 1 + specText.substring(0, match.range.first).count { it == '\n' }
                    violations.add(
                        "SPEC.md:$line references internal type '$typeName' (describe behavior/contracts instead of internal names).",
                    )
                }
            }
        }

        // 2. Offline boundary: source AndroidManifest.xml files & Gradle dependencies
        val xmlFactory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val androidNs = "http://schemas.android.com/apk/res/android"
        val toolsNs = "http://schemas.android.com/tools"

        val manifests = repoRoot.walkTopDown()
            .onEnter { dir -> dir.name !in setOf("build", ".gradle", ".git", ".agent", ".kotlin") }
            .filter { it.isFile && it.name == "AndroidManifest.xml" }
            .toList()

        manifests.forEach { mf ->
            val relPath = mf.relativeTo(repoRoot).invariantSeparatorsPath
            val doc = xmlFactory.newDocumentBuilder().parse(mf)
            val permNodes = doc.getElementsByTagName("uses-permission")
            val removedInAppManifest = mutableSetOf<String>()
            for (i in 0 until permNodes.length) {
                val el = permNodes.item(i) as Element
                val permName = el.getAttributeNS(androidNs, "name")
                val nodeOp = el.getAttributeNS(toolsNs, "node")
                if (permName in forbiddenPermissions) {
                    if (nodeOp == "remove") {
                        removedInAppManifest.add(permName)
                    } else {
                        violations.add("$relPath declares forbidden permission '$permName'.")
                    }
                }
            }
            if (relPath == "app/src/main/AndroidManifest.xml") {
                listOf(
                    "android.permission.INTERNET",
                    "android.permission.ACCESS_NETWORK_STATE",
                ).forEach { requiredStrip ->
                    if (requiredStrip !in removedInAppManifest) {
                        violations.add("$relPath must explicitly strip '$requiredStrip' via tools:node=\"remove\".")
                    }
                }
            }
        }

        val forbiddenDepTokens = listOf(
            "ok" + "http3?",
            "retro" + "fit2?",
            "ktor-" + "client",
            "fire" + "base-",
            "play-services-" + "ads",
            "app" + "metrica",
            "apps" + "flyer",
            "mind" + "box",
        )
        val forbiddenDepRegex = Regex(
            """\b(${forbiddenDepTokens.joinToString("|")})\b""",
            RegexOption.IGNORE_CASE,
        )
        val buildConfigFiles = listOf(
            File(repoRoot, "gradle/libs.versions.toml"),
            File(repoRoot, "settings.gradle.kts"),
            File(repoRoot, "app/build.gradle.kts"),
            File(repoRoot, "core/domain/build.gradle.kts"),
            File(repoRoot, "core/parser/build.gradle.kts"),
            File(repoRoot, "core/data/build.gradle.kts"),
        ).filter { it.exists() }

        buildConfigFiles.forEach { gf ->
            val relPath = gf.relativeTo(repoRoot).invariantSeparatorsPath
            gf.readLines().forEachIndexed { idx, line ->
                val trimmed = line.trim()
                if (!trimmed.startsWith("//") && !trimmed.startsWith("#")) {
                    forbiddenDepRegex.find(trimmed)?.let { m ->
                        violations.add("$relPath:${idx + 1} references forbidden network/tracker dependency '${m.groupValues[1]}'.")
                    }
                }
            }
        }

        // 3. English (values/strings.xml) <-> Russian (values-ru/strings.xml) 100% localization parity
        val formatSpecRegex = Regex("""%(?:\d+\$)?[-+# 0,(]*(?:\d+)?(?:\.\d+)?[a-zA-Z]""")
        fun normalizeSpecs(text: String): List<String> {
            var idx = 1
            return formatSpecRegex.findAll(text).map { m ->
                val s = m.value
                if ("$" in s) s else "%${idx++}$${s.last()}"
            }.sorted().toList()
        }

        fun parseStringsXml(file: File): Pair<Map<String, String>, Map<String, Map<String, String>>> {
            val strings = linkedMapOf<String, String>()
            val plurals = linkedMapOf<String, Map<String, String>>()
            val doc = xmlFactory.newDocumentBuilder().parse(file)
            val rootEl = doc.documentElement
            val children = rootEl.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i) as? Element ?: continue
                if (node.getAttribute("translatable") == "false") continue
                val name = node.getAttribute("name")
                if (name.isBlank()) continue
                when (node.tagName) {
                    "string" -> strings[name] = node.textContent.orEmpty()
                    "plurals" -> {
                        val items = linkedMapOf<String, String>()
                        val itemNodes = node.getElementsByTagName("item")
                        for (j in 0 until itemNodes.length) {
                            val itemEl = itemNodes.item(j) as Element
                            val qty = itemEl.getAttribute("quantity")
                            if (qty.isNotBlank()) {
                                items[qty] = itemEl.textContent.orEmpty()
                            }
                        }
                        plurals[name] = items
                    }
                }
            }
            return strings to plurals
        }

        val enStringsFile = File(repoRoot, "app/src/main/res/values/strings.xml")
        val ruStringsFile = File(repoRoot, "app/src/main/res/values-ru/strings.xml")
        if (!enStringsFile.exists() || !ruStringsFile.exists()) {
            violations.add("Both app/src/main/res/values/strings.xml and values-ru/strings.xml must exist.")
        } else {
            val (enStr, enPlur) = parseStringsXml(enStringsFile)
            val (ruStr, ruPlur) = parseStringsXml(ruStringsFile)

            (enStr.keys - ruStr.keys).sorted().forEach { k ->
                violations.add("values-ru/strings.xml is missing <string name=\"$k\">.")
            }
            (ruStr.keys - enStr.keys).sorted().forEach { k ->
                violations.add("values-ru/strings.xml has orphan <string name=\"$k\"> missing from default values/strings.xml.")
            }
            enStr.keys.intersect(ruStr.keys).sorted().forEach { k ->
                val enSpecs = normalizeSpecs(enStr.getValue(k))
                val ruSpecs = normalizeSpecs(ruStr.getValue(k))
                if (enSpecs != ruSpecs) {
                    violations.add("Format specifier mismatch for <string name=\"$k\">: EN=$enSpecs vs RU=$ruSpecs.")
                }
            }

            (enPlur.keys - ruPlur.keys).sorted().forEach { k ->
                violations.add("values-ru/strings.xml is missing <plurals name=\"$k\">.")
            }
            (ruPlur.keys - enPlur.keys).sorted().forEach { k ->
                violations.add("values-ru/strings.xml has orphan <plurals name=\"$k\"> missing from default values/strings.xml.")
            }
            val requiredRuQuantities = setOf("one", "few", "many", "other")
            ruPlur.forEach { (k, items) ->
                val missingQty = requiredRuQuantities - items.keys
                if (missingQty.isNotEmpty()) {
                    violations.add("values-ru/strings.xml <plurals name=\"$k\"> is missing quantities: ${missingQty.sorted()}.")
                }
                val enItems = enPlur[k]
                if (enItems != null && enItems.isNotEmpty()) {
                    val expectedSpecs = normalizeSpecs(enItems.values.first())
                    items.forEach { (qty, text) ->
                        val ruSpecs = normalizeSpecs(text)
                        if (ruSpecs != expectedSpecs) {
                            violations.add("Format specifier mismatch in values-ru <plurals name=\"$k\"> [$qty]: EN=$expectedSpecs vs RU=$ruSpecs.")
                        }
                    }
                }
            }
        }

        // 4. Hardcoded user-facing UI strings & default Material 3 purple token guardrails
        val m3PurpleRegex = Regex("""0xFF(?:6750A4|625B71|7D5260|D0BCFF|CCC2DC)""", RegexOption.IGNORE_CASE)
        val hardcodedTextRegex = Regex("""\bText\s*\(\s*(?:text\s*=\s*)?"([^"${'$'}\n]{2,})"""")
        val hardcodedUiPatterns = listOf(
            "Toast.makeText" to Regex("""Toast\s*\.\s*makeText\s*\([^)]*""""),
            "AlertDialog text" to Regex("""\.\s*set(?:Title|Message|PositiveButton|NeutralButton|NegativeButton)\s*\(\s*""""),
            "contentDescription" to Regex("""\bcontentDescription\s*=\s*""""),
        )
        val allowedShortLiterals = setOf("FB2", "FB3", "EPUB", "Folio", "Aa")

        kotlinFiles.forEach { file ->
            val relPath = file.relativeTo(repoRoot).invariantSeparatorsPath
            val lines = file.readLines()
            var inPreview = false
            lines.forEachIndexed { idx, rawLine ->
                val commentIdx = rawLine.indexOf("//")
                val line = if (commentIdx >= 0) rawLine.substring(0, commentIdx) else rawLine
                if ("@Preview" in line) {
                    inPreview = true
                }
                m3PurpleRegex.find(line)?.let {
                    violations.add("$relPath:${idx + 1} uses default Material 3 purple (${it.value}); use Folio LitRes tokens.")
                }
                if (!inPreview) {
                    hardcodedTextRegex.findAll(line).forEach { m ->
                        val literal = m.groupValues[1]
                        if (literal.any { it.isLetter() } && literal !in allowedShortLiterals) {
                            violations.add("$relPath:${idx + 1} has hardcoded Compose Text(\"$literal\") (move to strings.xml).")
                        }
                    }
                    hardcodedUiPatterns.forEach { (label, regex) ->
                        if (regex.containsMatchIn(line)) {
                            violations.add("$relPath:${idx + 1} has hardcoded UI string in $label (move to strings.xml).")
                        }
                    }
                }
            }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "Spec & invariant checks failed:\n" + violations.joinToString("\n") { " - $it" },
            )
        }
    }
}

tasks.register("checkMergedManifestInvariants") {
    group = "verification"
    description = "Verifies that the merged debug AndroidManifest.xml contains zero forbidden network/ad/billing permissions."
    dependsOn(":app:processDebugManifest")

    val repoRoot = layout.projectDirectory.asFile
    doLast {
        val mergedManifestsDir = File(repoRoot, "app/build/intermediates/merged_manifests/debug")
        val mergedManifests = if (mergedManifestsDir.exists()) {
            mergedManifestsDir.walkTopDown().filter { it.isFile && it.name == "AndroidManifest.xml" }.toList()
        } else {
            emptyList()
        }
        if (mergedManifests.isEmpty()) {
            throw GradleException("Merged debug AndroidManifest.xml not found under app/build/intermediates/merged_manifests/debug.")
        }

        val violations = mutableListOf<String>()
        mergedManifests.forEach { mf ->
            val text = mf.readText()
            forbiddenPermissions.forEach { perm ->
                if (text.contains(perm)) {
                    violations.add("Merged manifest ${mf.relativeTo(repoRoot).invariantSeparatorsPath} declares forbidden permission '$perm'.")
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Merged manifest offline checks failed:\n" + violations.joinToString("\n") { " - $it" },
            )
        }
    }
}

tasks.register("ktlintFormat") {
    group = "formatting"
    description = "Formats Kotlin source and script files across all modules."
    dependsOn(
        ":core:domain:ktlintFormat",
        ":core:parser:ktlintFormat",
        ":core:data:ktlintFormat",
        ":app:ktlintFormat",
    )
}

tasks.register("verify") {
    group = "verification"
    description = "Runs spec/invariant checks, ktlint formatting checks, JVM unit tests, strict Android Lint, debug APK assembly, and merged manifest audit."
    dependsOn(
        "checkSpecAndInvariants",
        ":core:domain:ktlintCheck",
        ":core:parser:ktlintCheck",
        ":core:data:ktlintCheck",
        ":app:ktlintCheck",
        ":core:domain:test",
        ":core:parser:testDebugUnitTest",
        ":core:data:testDebugUnitTest",
        ":app:testDebugUnitTest",
        ":core:parser:lintDebug",
        ":core:data:lintDebug",
        ":app:lintDebug",
        ":app:assembleDebug",
        "checkMergedManifestInvariants",
    )
}
