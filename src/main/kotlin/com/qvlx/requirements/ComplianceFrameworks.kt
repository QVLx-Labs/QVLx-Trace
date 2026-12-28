package com.qvlx.requirements

import java.awt.Color

/** Framework presets provide classification labels only; they do not establish compliance. */
object ComplianceFrameworks {
    /**
     * [baseLabel] is the profile label that ranks and filters the classification. It differs
     * from [label] only for an ISO 26262 decomposition such as `ASIL B(D)`, whose base is `ASIL B`.
     */
    data class Classification(
        val label: String,
        val description: String,
        val rank: Int,
        val color: Color,
        val baseLabel: String = label
    )

    data class Profile(
        val id: String,
        val displayName: String,
        val classificationName: String,
        val note: String,
        val classifications: List<Classification>,
        val taxonomySource: TaxonomySource,
        val aliases: Map<String, Set<String>> = emptyMap(),
        val asilDecomposition: Boolean = false
    ) {
        /**
         * Resolves a written value to a profile label. An exact label wins; otherwise labels and
         * aliases match ignoring case, spaces, hyphens, underscores and dots ("ASIL-D", "sil3").
         */
        fun classify(value: String?): Classification {
            val trimmed = value?.trim().orEmpty()
            if (trimmed.isEmpty()) return unspecified
            classifications.firstOrNull { it.label.equals(trimmed, ignoreCase = true) }?.let { return it }
            val key = matchKey(trimmed)
            return classifications.firstOrNull { classification ->
                matchKey(classification.label) == key ||
                    aliases[classification.label].orEmpty().any { matchKey(it) == key }
            } ?: decomposition(key) ?: unspecified
        }

        fun canonicalLabel(value: String?): String =
            classify(value).takeUnless { it.rank == Int.MAX_VALUE }?.label ?: value?.trim().orEmpty()

        /** [classificationName] as it reads mid-sentence: acronyms keep their case ("ASIL", "(SIL)"). */
        val classificationTerm: String
            get() = classificationName.split(' ').joinToString(" ") { word ->
                if (word.startsWith('(') || word.count(Char::isUpperCase) > 1) word else word.lowercase()
            }

        /** "a software level", "an ASIL". */
        val classificationTermWithArticle: String
            get() = (if (classificationTerm.first().uppercaseChar() in "AEIOU") "an " else "a ") + classificationTerm

        /** ISO 26262-9 decomposition notation: `ASIL X(Y)` or `QM(Y)`, valid when X is not above Y. */
        private fun decomposition(key: String): Classification? {
            if (!asilDecomposition) return null
            val match = DECOMPOSITION.matchEntire(key) ?: return null
            val decomposed = classify(match.groupValues[1])
            val original = classify(match.groupValues[2])
            if (decomposed.rank == Int.MAX_VALUE || original.rank == Int.MAX_VALUE || decomposed.rank < original.rank) {
                return null
            }
            return decomposed.copy(
                label = "${decomposed.label}(${original.label.removePrefix("ASIL ")})",
                description = "${decomposed.label} after decomposition of ${original.label} (ISO 26262-9); " +
                    "${original.label} still applies where the standard requires the ASIL before decomposition",
                baseLabel = decomposed.label
            )
        }

        override fun toString(): String = displayName
    }

    private val DECOMPOSITION = Regex("""(?:ASIL)?([ABCD]|QM)\((?:ASIL)?([ABCD])\)""")
    private val SEPARATORS = Regex("""[\s\-_.]+""")
    private val ROMAN = Regex("[IVX]+")

    private fun matchKey(value: String): String = value.uppercase().replace(SEPARATORS, "")

    /** Bare letters, digits and roman numerals mean different things in different standards. */
    private fun isDistinctive(value: String): Boolean {
        val key = matchKey(value)
        return key.length > 1 && !key.all(Char::isDigit) && !key.matches(ROMAN)
    }

    /**
     * Standard-defined frameworks, other than [active], in which [value] is a recognizable
     * classification. Ambiguous values such as "A" or "3" never produce a hint.
     */
    fun frameworksDefining(value: String, active: Profile): List<Profile> =
        if (!isDistinctive(value)) emptyList()
        else profiles.filter {
            it.id != active.id && it.taxonomySource == TaxonomySource.STANDARD_DEFINED &&
                it.classify(value).rank != Int.MAX_VALUE
        }

    /** The accepted spellings shown in Settings, using the most critical label as the example. */
    fun labelGuide(profile: Profile): String {
        val labels = profile.classifications.joinToString { it.label }
        if (labels.isEmpty()) return "No standard labels; enter the project-approved labels below."
        val first = profile.classifications.first().label
        val examples = (profile.aliases[first].orEmpty().toList() + listOfNotNull(
            first.takeIf { ' ' in it }?.replace(' ', '-')
        )).take(5)
        return buildString {
            append("Labels: ").append(labels).append('.')
            if (examples.isNotEmpty()) append(" Also accepted: ").append(examples.joinToString()).append(", ignoring case and separators.")
            if (profile.asilDecomposition) append(" Decomposition: ASIL B(D), QM(D).")
        }
    }

    enum class TaxonomySource { STANDARD_DEFINED, PROJECT_DEFINED }

    private val colors = listOf(
        Color(220, 50, 47), Color(230, 105, 35), Color(233, 155, 35),
        Color(0, 145, 145), Color(76, 145, 80)
    )
    private val unspecified = Classification("?", "Unspecified classification", Int.MAX_VALUE, Color(158, 158, 158))

    private fun profile(
        id: String,
        name: String,
        classificationName: String,
        labelsMostCriticalFirst: List<Pair<String, String>>,
        note: String,
        taxonomySource: TaxonomySource = TaxonomySource.STANDARD_DEFINED,
        aliases: Map<String, Set<String>> = emptyMap(),
        asilDecomposition: Boolean = false
    ) = Profile(
        id, name, classificationName, note,
        labelsMostCriticalFirst.mapIndexed { index, (label, description) ->
            Classification(label, description, index, colors[index.coerceAtMost(colors.lastIndex)])
        },
        taxonomySource,
        aliases,
        asilDecomposition
    )

    private fun prefixedAliases(labels: List<String>, prefixes: List<String>) =
        labels.associateWith { label -> prefixes.map { "$it $label" }.toSet() }

    private fun silAliases(levels: IntRange, basicIntegrity: Boolean = false) =
        levels.associate { level ->
            "SIL $level" to setOfNotNull(
                level.toString(), "Safety Integrity Level $level",
                "Basic Integrity".takeIf { basicIntegrity && level == 0 }
            )
        }

    private val aerospaceLevels = listOf("A", "B", "C", "D", "E")

    /** DO-178C 2.3: the software level is also known as the item development assurance level (IDAL). */
    private val softwareLevelAliases =
        prefixedAliases(aerospaceLevels, listOf("Level", "Software Level", "SW Level", "DAL", "IDAL"))

    val profiles: List<Profile> = listOf(
        profile("DO178C", "RTCA DO-178C", "Software level", listOf(
            "A" to "Catastrophic failure condition", "B" to "Hazardous or severe-major failure condition",
            "C" to "Major failure condition", "D" to "Minor failure condition", "E" to "No effect"
        ), "Software levels A–E; coordinate with the system safety assessment.",
            aliases = softwareLevelAliases),
        profile("DO178B", "RTCA DO-178B", "Software level", listOf(
            "A" to "Catastrophic", "B" to "Hazardous or severe-major", "C" to "Major", "D" to "Minor", "E" to "No effect"
        ), "Legacy edition. Select only when required by the approved project basis.",
            aliases = softwareLevelAliases),
        profile("DO278A", "RTCA DO-278A", "Assurance level (AL)", listOf(
            "AL1" to "Assurance level 1 (most rigorous)", "AL2" to "Assurance level 2",
            "AL3" to "Assurance level 3", "AL4" to "Assurance level 4 (CNS/ATM-specific, between AL3 and AL5)",
            "AL5" to "Assurance level 5", "AL6" to "Assurance level 6 (no safety effect)"
        ), "Ground-based CNS/ATM software assurance levels AL1–AL6; coordinate with the safety assessment.",
            aliases = (1..6).associate { "AL$it" to setOf("Assurance Level $it") }),
        profile("ISO26262", "ISO 26262", "ASIL", listOf(
            "ASIL D" to "Highest Automotive Safety Integrity Level", "ASIL C" to "High",
            "ASIL B" to "Medium", "ASIL A" to "Lowest non-QM ASIL", "QM" to "Quality management"
        ), "ASIL is a hazard-derived automotive classification; it is not equivalent to a DO-178 level.",
            aliases = listOf("D", "C", "B", "A").associate {
                "ASIL $it" to setOf(it, "Automotive Safety Integrity Level $it")
            } + ("QM" to setOf("ASIL QM", "Quality Management")),
            asilDecomposition = true),
        profile("IEC62304", "IEC 62304", "Software safety class", listOf(
            "C" to "Software system failure could result in death or serious injury",
            "B" to "Software system failure could result in non-serious injury",
            "A" to "Software system failure cannot result in injury"
        ), "Software safety classes A–C; assess with the applicable risk-management process.",
            aliases = prefixedAliases(listOf("A", "B", "C"),
                listOf("Class", "Safety Class", "Software Safety Class", "Software Class"))),
        profile("IEC61508", "IEC 61508", "Safety Integrity Level (SIL)", (4 downTo 1).map {
            "SIL $it" to "Safety Integrity Level $it"
        }, "Generic functional-safety SIL scale; do not infer a SIL from source annotations.",
            aliases = silAliases(1..4)),
        profile("IEC61511", "IEC 61511", "Safety Integrity Level (SIL)", (4 downTo 1).map {
            "SIL $it" to "Safety Integrity Level $it"
        }, "Process-industry sector standard using SIL 1–4.", aliases = silAliases(1..4)),
        profile("EN50128", "EN 50128", "Software Integrity Level (SIL)", (4 downTo 0).map {
            "SIL $it" to "Railway Software Integrity Level $it"
        }, "Railway software integrity classification; confirm the applicable edition and project process.",
            aliases = silAliases(0..4, basicIntegrity = true)),
        profile("DO254", "RTCA DO-254", "Design Assurance Level (DAL)", listOf(
            "A" to "Catastrophic", "B" to "Hazardous or severe-major", "C" to "Major", "D" to "Minor", "E" to "No effect"
        ), "Hardware design assurance; confirm project-specific scope and assessment.",
            aliases = prefixedAliases(aerospaceLevels, listOf("DAL", "IDAL", "Level", "Design Assurance Level"))),
        profile("ARP4754", "SAE ARP4754A/B", "Development Assurance Level (DAL)", listOf(
            "A" to "Catastrophic", "B" to "Hazardous", "C" to "Major", "D" to "Minor", "E" to "No effect"
        ), "System development assurance; select the applicable revision and agree with the safety assessment.",
            aliases = prefixedAliases(aerospaceLevels,
                listOf("DAL", "FDAL", "IDAL", "Level", "Development Assurance Level"))),
        profile("ARP4761", "SAE ARP4761A", "Failure condition severity", listOf(
            "Catastrophic" to "Catastrophic", "Hazardous" to "Hazardous", "Major" to "Major",
            "Minor" to "Minor", "No Effect" to "No effect"
        ), "Safety assessment guidance; this describes failure conditions, not a software assurance level.",
            aliases = mapOf(
                "Catastrophic" to setOf("CAT"),
                "Hazardous" to setOf("HAZ", "Hazardous/Severe-Major", "Severe-Major"),
                "Major" to setOf("MAJ"),
                "Minor" to setOf("MIN"),
                "No Effect" to setOf("NSE", "No Safety Effect")
            )),
        profile("IEC62061", "IEC 62061", "Safety Integrity Level (SIL)", (3 downTo 1).map {
            "SIL $it" to "Machinery functional-safety integrity level $it"
        }, "Machinery sector standard; confirm scope and edition with the safety lifecycle.",
            aliases = silAliases(1..3)),
        profile("ISO13849", "ISO 13849-1", "Performance level (PL)", listOf(
            "PL e" to "Highest performance level", "PL d" to "Performance level d",
            "PL c" to "Performance level c", "PL b" to "Performance level b", "PL a" to "Lowest performance level"
        ), "Machinery safety-related control parts; the required PL comes from the risk assessment.",
            aliases = listOf("e", "d", "c", "b", "a").associate { "PL $it" to setOf(it, "Performance Level $it") }),
        profile("EN50129", "EN 50129", "Safety Integrity Level (SIL)", (4 downTo 0).map {
            "SIL $it" to "Railway safety integrity level $it"
        }, "Railway signalling safety; confirm applicable edition and system boundary.",
            aliases = silAliases(0..4, basicIntegrity = true)),
        profile("EN50716", "EN 50716", "Software Integrity Level (SIL)", (4 downTo 0).map {
            "SIL $it" to "Railway software integrity level $it"
        }, "Railway software standard; check the project transition from legacy EN 50128.",
            aliases = silAliases(0..4, basicIntegrity = true)),
        projectDefined("ISO21448", "ISO 21448 (SOTIF)", "SOTIF risk classification", "SOTIF uses scenario and risk-based analysis; no universal source-code criticality labels are imposed here."),
        projectDefined("ISO8800", "ISO/PAS 8800", "AI safety classification", "Use project-approved AI safety/risk categories; this preset intentionally does not invent standard labels."),
        projectDefined("ISO14971", "ISO 14971", "Risk classification", "Risk acceptability criteria and scales are defined by the risk-management process, not by a universal label set."),
        projectDefined("EN50126", "EN 50126", "Railway risk classification", "RAMS lifecycle standard; configure project-approved hazard or risk labels."),
        projectDefined("IEC60880", "IEC 60880", "Nuclear software classification", "Nuclear safety classification depends on plant and project context; configure approved labels."),
        projectDefined("IEC61513", "IEC 61513", "Nuclear system classification", "Configure the project-approved nuclear safety class or category; no inferred mapping is applied."),
        projectDefined("IEC62138", "IEC 62138", "Nuclear software classification", "Configure the approved software category; do not infer from a different nuclear standard."),
        projectDefined("ECSS40", "ECSS-E-ST-40", "Software criticality", "ECSS-Q-ST-80 defines software criticality categories A–D (A most critical); enter them or your approved tailoring, most critical first."),
        projectDefined("ECSS80", "ECSS-Q-ST-80", "Software assurance classification", "Software criticality categories A–D (A most critical) or your approved tailoring; enter them most critical first."),
        profile("MIL882", "MIL-STD-882", "Mishap severity", listOf(
            "I" to "Catastrophic", "II" to "Critical", "III" to "Marginal", "IV" to "Negligible"
        ), "Mishap severity categories classify hazards/consequences, not software assurance levels.",
            aliases = listOf("I" to 1, "II" to 2, "III" to 3, "IV" to 4).associate { (roman, arabic) ->
                roman to setOf(
                    "$arabic", "Cat $roman", "Category $roman", "Category $arabic", "Severity Category $arabic",
                    listOf("Catastrophic", "Critical", "Marginal", "Negligible")[arabic - 1]
                )
            }),
        profile("CUSTOM", "Custom / other framework", "Classification", emptyList(),
            "Enter project-approved classification labels below, most critical first. Define their meaning outside this plugin.",
            TaxonomySource.PROJECT_DEFINED)
    )

    fun get(id: String?): Profile = profiles.firstOrNull { it.id == id } ?: profiles.first()

    private fun projectDefined(id: String, name: String, classificationName: String, note: String) =
        profile(id, name, classificationName, emptyList(), note, TaxonomySource.PROJECT_DEFINED)

    fun classification(profile: Profile, value: String?): Classification {
        return profile.classify(value)
    }

    fun withCustomLabels(profile: Profile, labels: String): Profile {
        if (profile.taxonomySource != TaxonomySource.PROJECT_DEFINED) return profile
        val custom = labels.split(',', '\n').map(String::trim).filter(String::isNotEmpty)
            .fold(mutableListOf<String>()) { values, label ->
                if (values.none { it.equals(label, ignoreCase = true) }) values += label
                values
            }
            .mapIndexed { index, label ->
                Classification(label, "Project-defined classification: $label", index, colors[index.coerceAtMost(colors.lastIndex)])
            }
        return profile.copy(classifications = custom)
    }
}
