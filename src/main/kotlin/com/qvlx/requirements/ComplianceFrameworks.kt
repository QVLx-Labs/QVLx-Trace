package com.qvlx.requirements

import java.awt.Color

/** Framework presets provide classification labels only; they do not establish compliance. */
object ComplianceFrameworks {
    data class Classification(val label: String, val description: String, val rank: Int, val color: Color)
    data class Profile(
        val id: String,
        val displayName: String,
        val classificationName: String,
        val note: String,
        val classifications: List<Classification>,
        val taxonomySource: TaxonomySource,
        val aliases: Map<String, Set<String>> = emptyMap()
    ) {
        fun classify(value: String?): Classification {
            val normalized = value?.trim().orEmpty()
            if (normalized.isEmpty()) return unspecified
            return classifications.firstOrNull { classification ->
                (setOf(classification.label) + aliases[classification.label].orEmpty())
                    .any { it.equals(normalized, ignoreCase = true) }
            } ?: unspecified
        }

        fun canonicalLabel(value: String?): String =
            classify(value).takeUnless { it.rank == Int.MAX_VALUE }?.label ?: value?.trim().orEmpty()

        override fun toString(): String = displayName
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
        aliases: Map<String, Set<String>> = emptyMap()
    ) = Profile(
        id, name, classificationName, note,
        labelsMostCriticalFirst.mapIndexed { index, (label, description) ->
            Classification(label, description, index, colors[index.coerceAtMost(colors.lastIndex)])
        },
        taxonomySource,
        aliases
    )

    private fun prefixedAliases(labels: List<String>, prefixes: List<String>) =
        labels.associateWith { label -> prefixes.map { "$it $label" }.toSet() }

    private fun silAliases(levels: IntRange) =
        levels.associate { level ->
            "SIL $level" to setOf(level.toString(), "Safety Integrity Level $level")
        }

    val profiles: List<Profile> = listOf(
        profile("DO178C", "RTCA DO-178C", "Software level", listOf(
            "A" to "Catastrophic failure condition", "B" to "Hazardous or severe-major failure condition",
            "C" to "Major failure condition", "D" to "Minor failure condition", "E" to "No effect"
        ), "Software levels A–E; coordinate with the system safety assessment.",
            aliases = prefixedAliases(listOf("A", "B", "C", "D", "E"),
                listOf("Level", "Software Level"))),
        profile("DO178B", "RTCA DO-178B", "Software level", listOf(
            "A" to "Catastrophic", "B" to "Hazardous or severe-major", "C" to "Major", "D" to "Minor", "E" to "No effect"
        ), "Legacy edition. Select only when required by the approved project basis.",
            aliases = prefixedAliases(listOf("A", "B", "C", "D", "E"),
                listOf("Level", "Software Level"))),
        profile("ISO26262", "ISO 26262", "ASIL", listOf(
            "ASIL D" to "Highest Automotive Safety Integrity Level", "ASIL C" to "High",
            "ASIL B" to "Medium", "ASIL A" to "Lowest non-QM ASIL", "QM" to "Quality management"
        ), "ASIL is a hazard-derived automotive classification; it is not equivalent to a DO-178 level.",
            aliases = mapOf(
                "ASIL D" to setOf("D"), "ASIL C" to setOf("C"),
                "ASIL B" to setOf("B"), "ASIL A" to setOf("A")
            )),
        profile("IEC62304", "IEC 62304", "Software safety class", listOf(
            "C" to "Software system failure could result in death or serious injury",
            "B" to "Software system failure could result in non-serious injury",
            "A" to "Software system failure cannot result in injury"
        ), "Software safety classes A–C; assess with the applicable risk-management process.",
            aliases = prefixedAliases(listOf("A", "B", "C"), listOf("Class"))),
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
            aliases = silAliases(0..4)),
        profile("DO254", "RTCA DO-254", "Design Assurance Level (DAL)", listOf(
            "A" to "Catastrophic", "B" to "Hazardous or severe-major", "C" to "Major", "D" to "Minor", "E" to "No effect"
        ), "Hardware design assurance; confirm project-specific scope and assessment.",
            aliases = prefixedAliases(listOf("A", "B", "C", "D", "E"), listOf("DAL"))),
        profile("ARP4754", "SAE ARP4754A/B", "Development Assurance Level (DAL)", listOf(
            "A" to "Catastrophic", "B" to "Hazardous", "C" to "Major", "D" to "Minor", "E" to "No effect"
        ), "System development assurance; select the applicable revision and agree with the safety assessment.",
            aliases = prefixedAliases(listOf("A", "B", "C", "D", "E"), listOf("DAL"))),
        profile("ARP4761", "SAE ARP4761A", "Failure condition severity", listOf(
            "Catastrophic" to "Catastrophic", "Hazardous" to "Hazardous", "Major" to "Major",
            "Minor" to "Minor", "No Effect" to "No effect"
        ), "Safety assessment guidance; this describes failure conditions, not a software assurance level."),
        profile("IEC62061", "IEC 62061", "Safety Integrity Level (SIL)", (3 downTo 1).map {
            "SIL $it" to "Machinery functional-safety integrity level $it"
        }, "Machinery sector standard; confirm scope and edition with the safety lifecycle.",
            aliases = silAliases(1..3)),
        profile("EN50129", "EN 50129", "Safety Integrity Level (SIL)", (4 downTo 0).map {
            "SIL $it" to "Railway safety integrity level $it"
        }, "Railway signalling safety; confirm applicable edition and system boundary.",
            aliases = silAliases(0..4)),
        profile("EN50716", "EN 50716", "Software Integrity Level (SIL)", (4 downTo 0).map {
            "SIL $it" to "Railway software integrity level $it"
        }, "Railway software standard; check the project transition from legacy EN 50128.",
            aliases = silAliases(0..4)),
        projectDefined("ISO21448", "ISO 21448 (SOTIF)", "SOTIF risk classification", "SOTIF uses scenario and risk-based analysis; no universal source-code criticality labels are imposed here."),
        projectDefined("ISO8800", "ISO/PAS 8800", "AI safety classification", "Use project-approved AI safety/risk categories; this preset intentionally does not invent standard labels."),
        projectDefined("ISO14971", "ISO 14971", "Risk classification", "Risk acceptability criteria and scales are defined by the risk-management process, not by a universal label set."),
        projectDefined("EN50126", "EN 50126", "Railway risk classification", "RAMS lifecycle standard; configure project-approved hazard or risk labels."),
        projectDefined("IEC60880", "IEC 60880", "Nuclear software classification", "Nuclear safety classification depends on plant and project context; configure approved labels."),
        projectDefined("IEC61513", "IEC 61513", "Nuclear system classification", "Configure the project-approved nuclear safety class or category; no inferred mapping is applied."),
        projectDefined("IEC62138", "IEC 62138", "Nuclear software classification", "Configure the approved software category; do not infer from a different nuclear standard."),
        projectDefined("ECSS40", "ECSS-E-ST-40", "Software criticality", "Configure project-approved space software criticality categories."),
        projectDefined("ECSS80", "ECSS-Q-ST-80", "Software assurance classification", "Configure project-approved assurance or risk categories."),
        profile("MIL882", "MIL-STD-882", "Mishap severity", listOf(
            "I" to "Catastrophic", "II" to "Critical", "III" to "Marginal", "IV" to "Negligible"
        ), "Mishap severity categories classify hazards/consequences, not software assurance levels."),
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
