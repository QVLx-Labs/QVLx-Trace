package com.qvlx.requirements

/** Pure naming rules for C and C++ trace declarations. */
object CppTraceNaming {
    fun qualifiedName(item: CppTraceParser.Item): String = item.declarationKey

    fun qualifiedName(relativePath: String, item: CppTraceParser.Item): String =
        if (item.isFileLocal) {
            "${relativePath.replace('\\', '/')}::${item.declarationKey}"
        } else {
            item.declarationKey
        }

    fun qualifiedName(filePath: List<String>, item: CppTraceParser.Item): String =
        (filePath + listOf(item.declarationKey)).filter(String::isNotEmpty).joinToString("::")

    fun overloadName(item: CppTraceParser.Item): String =
        if (item.kind.isFunction) {
            "${qualifiedName(item).substringBeforeLast('(')}(${item.normalizedParameters})"
        } else {
            qualifiedName(item)
        }

    fun parentName(filePath: List<String>, item: CppTraceParser.Item): String? {
        val type = item.ownerType ?: return null
        val module = filePath + item.namespacePath
        return if (module.isEmpty() || type == module.joinToString("::") ||
            type.startsWith(module.joinToString("::") + "::")
        ) type else (module + type).joinToString("::")
    }

    fun parentName(item: CppTraceParser.Item): String? = parentName(emptyList(), item)

    fun displayName(item: CppTraceParser.Item): String {
        val leaf = if (item.kind.isFunction) "${item.name}(${item.normalizedParameters})" else item.name
        val owner = item.ownerType?.substringAfterLast("::")
        return if (owner == null || item.kind.isType) leaf else "$owner::$leaf"
    }

    fun isTestPath(relativePath: String): Boolean {
        return isTestPath(relativePath, relativePath.replace('\\', '/').substringAfterLast('/'))
    }

    fun isTestPath(relativePath: String, fileName: String): Boolean {
        val normalized = relativePath.replace('\\', '/')
        val lowerName = fileName.lowercase()
        val testDirectories = setOf("test", "tests", "testing", "unittest", "unittests")
        val sourceStem = fileName.substringBeforeLast('.')
        val lowerStem = sourceStem.lowercase()
        return normalized.split('/').any { it.lowercase() in testDirectories } ||
            lowerName.startsWith("test_") ||
            lowerStem.endsWith("_test") ||
            lowerStem.endsWith("_tests") ||
            sourceStem.endsWith("Test") ||
            sourceStem.endsWith("Tests")
    }

    fun sourceName(relativePath: String): List<String> =
        relativePath.replace('\\', '/').removeSuffixFromExtension().substringAfterLast('/').let(::listOf)

    fun normalizeParameters(parameters: String): String {
        val lexer = CppTraceParser.lex("f($parameters) {}")
        val open = lexer.indexOfFirst { it.isPunct("(") }
        if (open < 0) return parameters.trim()
        val close = CppTraceParser.run {
            var depth = 0
            var result = open
            for (i in open until lexer.size) {
                if (lexer[i].isPunct("(")) depth++
                if (lexer[i].isPunct(")")) {
                    depth--
                    if (depth == 0) {
                        result = i
                        break
                    }
                }
            }
            result
        }
        return lexer.subList(open + 1, close).joinToString("") { it.text }
            .replace(Regex("\\s+"), " ")
            .replace(Regex("\\s*::\\s*"), "::")
            .replace(Regex("\\s*,\\s*"), ",")
            .replace(Regex("\\s*([*&])\\s*"), "$1")
    }

    private fun String.removeSuffixFromExtension(): String {
        val slash = lastIndexOf('/').coerceAtLeast(-1)
        val dot = lastIndexOf('.')
        return if (dot > slash) substring(0, dot) else this
    }
}
