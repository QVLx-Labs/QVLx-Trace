package com.qvlx.requirements

object RequirementsReportCsv {
    fun encodeCell(value: String): String {
        val sanitized = value.takeIf { it.isNotEmpty() }?.let {
            if (it.first() in setOf('=', '+', '-', '@') || it.startsWith('\t') || it.startsWith('\r')) {
                "'$it"
            } else {
                it
            }
        } ?: ""
        return "\"${sanitized.replace("\"", "\"\"")}\""
    }

    fun encodeRow(values: Iterable<String>): String = values.joinToString(",", transform = ::encodeCell)
}
