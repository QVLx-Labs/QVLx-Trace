package com.qvlx.requirements

object RequirementsViewLogic {
    data class ClassificationOption(
        val displayName: String,
        val value: String?,
        val unspecified: Boolean = false,
        val invalid: Boolean = false
    ) {
        override fun toString(): String = displayName
    }

    enum class NavigationDisposition {
        IGNORE,
        SELECT,
        RESET_FILTERS_AND_SELECT,
        REFRESH,
        NOT_FOUND
    }

    fun classificationOptions(
        classificationName: String,
        labels: List<String>
    ): List<ClassificationOption> {
        val acronym = Regex("""\(([^)]+)\)""").find(classificationName)?.groupValues?.get(1)?.trim()
        return listOf(ClassificationOption("All classifications", null)) +
            labels.map { label ->
                val displayName = if (!acronym.isNullOrBlank() &&
                    !label.startsWith("$acronym ", ignoreCase = true)
                ) {
                    "$acronym $label"
                } else {
                    label
                }
                ClassificationOption(displayName, label)
            } +
            ClassificationOption("Invalid classification", null, invalid = true) +
            ClassificationOption("Unspecified", null, unspecified = true)
    }

    fun matchesClassification(option: ClassificationOption, classification: String?): Boolean {
        val isValid = classification?.takeUnless(String::isBlank) != null
        return matchesClassification(option, classification, isValid)
    }

    fun matchesClassification(
        option: ClassificationOption,
        classification: String?,
        isValid: Boolean
    ): Boolean {
        return if (option.unspecified) {
            classification.isNullOrBlank() || classification == "?"
        } else if (option.invalid) {
            !classification.isNullOrBlank() && classification != "?" && !isValid
        } else {
            option.value == null || option.value.equals(classification, ignoreCase = true)
        }
    }

    fun modelRowForView(viewRow: Int, convertRowIndexToModel: (Int) -> Int): Int? =
        if (viewRow >= 0) convertRowIndexToModel(viewRow) else null

    fun viewRowForModel(modelRow: Int, convertRowIndexToView: (Int) -> Int): Int? =
        if (modelRow >= 0) convertRowIndexToView(modelRow) else null

    fun findExactElementIndex(
        stableIds: List<String>,
        displayNames: List<String>,
        requestedId: String
    ): Int = stableIds.indexOfFirst { it == requestedId }.takeIf { it >= 0 }
        ?: displayNames.indexOfFirst { it == requestedId }

    fun navigationDisposition(
        isProjectSource: Boolean,
        isScanned: Boolean,
        isVisible: Boolean,
        refreshAttempted: Boolean
    ): NavigationDisposition = when {
        !isProjectSource -> NavigationDisposition.IGNORE
        isVisible -> NavigationDisposition.SELECT
        isScanned -> NavigationDisposition.RESET_FILTERS_AND_SELECT
        !refreshAttempted -> NavigationDisposition.REFRESH
        else -> NavigationDisposition.NOT_FOUND
    }

    fun mayUseAnalysis(scanInProgress: Boolean, hasAnalysis: Boolean): Boolean =
        !scanInProgress && hasAnalysis
}
