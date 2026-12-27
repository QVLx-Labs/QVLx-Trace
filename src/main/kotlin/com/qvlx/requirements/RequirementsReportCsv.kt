package com.qvlx.requirements

object RequirementsReportCsv {
    fun encodeCell(value: String): String {
        val sanitized = value.takeIf { it.isNotEmpty() }?.let {
            val firstVisible = it.indexOfFirst { character ->
                !Character.isWhitespace(character) && !Character.isSpaceChar(character)
            }
            val formulaLike = firstVisible >= 0 && it[firstVisible] in setOf('=', '+', '-', '@')
            val controlPrefixed = it.first() in setOf('\t', '\r', '\n')
            if (formulaLike || controlPrefixed) {
                "'$it"
            } else {
                it
            }
        } ?: ""
        return "\"${sanitized.replace("\"", "\"\"")}\""
    }

    fun encodeRow(values: Iterable<String>): String = values.joinToString(",", transform = ::encodeCell)
}
