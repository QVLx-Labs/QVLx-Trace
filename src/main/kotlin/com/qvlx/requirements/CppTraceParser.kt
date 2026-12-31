package com.qvlx.requirements

/**
 * IDE-independent lexical analysis of C and C++ source for QVLx Trace.
 *
 * This is deliberately a lexical parser: it does not expand macros, read included
 * files, evaluate preprocessor conditions, or perform overload resolution.
 */
object CppTraceParser {
    const val DOC_TAG = "@requirements"

    val SUPPORTED_KEYS: List<String> = listOf("value", "jira_urls", "description", "classification")
    private val LIST_KEYS = setOf("value", "jira_urls")

    enum class ItemKind(val elementType: String) {
        FUNCTION("Function"),
        METHOD("Method"),
        CONSTRUCTOR("Constructor"),
        DESTRUCTOR("Destructor"),
        CLASS("Class"),
        STRUCT("Struct"),
        UNION("Union"),
        ENUM("Enum"),
        VARIABLE("Variable"),
        CONSTANT("Constant");

        val isType: Boolean get() = this == CLASS || this == STRUCT || this == UNION || this == ENUM
        val isValue: Boolean get() = this == VARIABLE || this == CONSTANT
        val isFunction: Boolean
            get() = this == FUNCTION || this == METHOD || this == CONSTRUCTOR || this == DESTRUCTOR
    }

    enum class MarkerSyntax { DOC_COMMENT }
    enum class LanguageMode { C, CPP }
    enum class OwnerKind { CLASS, STRUCT, UNION }

    data class Problem(val message: String, val startOffset: Int, val endOffset: Int)
    data class Span(val start: Int, val end: Int)

    data class MarkerEdits(
        val values: Map<String, Span>,
        val positional: Span?,
        val lastArgumentStart: Int?,
        val insertOffset: Int,
        val hasArgumentList: Boolean
    )

    data class Marker(
        val syntax: MarkerSyntax,
        val startOffset: Int,
        val endOffset: Int,
        val requirementIds: List<String>,
        val jiraUrls: List<String>,
        val description: String,
        val classification: String,
        val problems: List<Problem>,
        val edits: MarkerEdits? = null
    )

    data class Owner(val kind: OwnerKind, val typeName: String)

    data class Item(
        val kind: ItemKind,
        val name: String,
        val nameOffset: Int,
        val nameEndOffset: Int,
        val startOffset: Int,
        val endOffset: Int,
        val namespacePath: List<String>,
        val ownerType: String?,
        val isPublic: Boolean,
        val isStatic: Boolean,
        val isTest: Boolean,
        val conditions: List<String>,
        val parameterTypes: String,
        val hasBody: Boolean,
        val declarationKey: String,
        val marker: Marker?,
        val visibilityKnown: Boolean = true,
        val isInternalLinkage: Boolean = false,
        val hasExplicitExtern: Boolean = false
    ) {
        val modulePath: List<String> get() = namespacePath
        val preprocessorContext: List<String> get() = conditions
        val conditionalContext: List<String> get() = conditions
        val normalizedParameters: String get() = parameterTypes
        val cfg: List<String> get() = conditions
        val isFileLocal: Boolean
            get() = ownerType == null &&
                (isInternalLinkage || isStatic || "(anonymous namespace)" in namespacePath)
    }

    data class StrayMarker(val marker: Marker, val reason: String)
    data class Result(val items: List<Item>, val strayMarkers: List<StrayMarker>) {
        private val itemsByNameOffset: Map<Int, Item> by lazy { items.associateBy { it.nameOffset } }
        fun itemAtName(offset: Int): Item? = itemsByNameOffset[offset]
    }

    fun parse(
        source: CharSequence,
        languageMode: LanguageMode = LanguageMode.CPP
    ): Result = ItemParser(source, languageMode).parse()

    internal enum class TokenType { IDENT, STRING, LITERAL, PUNCT, DOC, PREPROCESSOR }

    internal class Token(
        val type: TokenType,
        val start: Int,
        val end: Int,
        val text: String,
        val contentStart: Int = start
    ) {
        fun isPunct(value: String): Boolean = type == TokenType.PUNCT && text == value
        fun isIdent(value: String): Boolean = type == TokenType.IDENT && text == value
        override fun toString(): String = "$type($text)@$start"
    }

    internal fun lex(source: CharSequence, from: Int = 0, to: Int = source.length): List<Token> {
        val result = mutableListOf<Token>()
        var i = from
        while (i < to) {
            val c = source[i]
            val next = if (i + 1 < to) source[i + 1] else '\u0000'
            when {
                c.isWhitespace() -> i++
                c == '/' && next == '/' -> {
                    val end = lineCommentEnd(source, i, to)
                    val third = if (i + 2 < to) source[i + 2] else '\u0000'
                    val fourth = if (i + 3 < to) source[i + 3] else '\u0000'
                    if ((third == '/' && fourth != '/') || third == '!') {
                        result += Token(TokenType.DOC, i, end, source.substring(i + 3, end), i + 3)
                    }
                    i = end
                }
                c == '/' && next == '*' -> {
                    val end = blockCommentEnd(source, i, to)
                    val third = if (i + 2 < to) source[i + 2] else '\u0000'
                    val fourth = if (i + 3 < to) source[i + 3] else '\u0000'
                    if (third == '!' || (third == '*' && fourth != '*' && fourth != '/')) {
                        val terminated = end >= i + 4 && source[end - 2] == '*' && source[end - 1] == '/'
                        val contentEnd = if (terminated) end - 2 else end
                        result += Token(TokenType.DOC, i, end, source.substring(i + 3, contentEnd), i + 3)
                    }
                    i = end
                }
                c == '#' && linePrefixIsWhitespace(source, from, i) -> {
                    val end = directiveEnd(source, i, to)
                    result += Token(TokenType.PREPROCESSOR, i, end, source.substring(i, end))
                    i = end
                }
                c == '"' -> {
                    val (end, text) = escapedString(source, i, to)
                    result += Token(TokenType.STRING, i, end, text)
                    i = end
                }
                c == '\'' -> {
                    val end = quotedEnd(source, i, to, '\'')
                    result += Token(TokenType.LITERAL, i, end, source.substring(i, end))
                    i = end
                }
                isIdentifierStart(c) -> {
                    val identifierEnd = identifierEnd(source, i, to)
                    val prefix = source.substring(i, identifierEnd)
                    val literal = prefixedStringOrChar(source, i, identifierEnd, to)
                    if (literal != null) {
                        result += literal.first
                        i = literal.second
                    } else {
                        result += Token(TokenType.IDENT, i, identifierEnd, prefix)
                        i = identifierEnd
                    }
                }
                c.isDigit() -> {
                    val end = numberEnd(source, i, to)
                    result += Token(TokenType.LITERAL, i, end, source.substring(i, end))
                    i = end
                }
                else -> {
                    val operator = longestOperator(source, i, to)
                    result += Token(TokenType.PUNCT, i, i + operator.length, operator)
                    i += operator.length
                }
            }
        }
        return result
    }

    private fun prefixedStringOrChar(
        source: CharSequence,
        start: Int,
        prefixEnd: Int,
        to: Int
    ): Pair<Token, Int>? {
        val prefix = source.substring(start, prefixEnd)
        if (prefixEnd >= to) return null
        val quote = source[prefixEnd]
        if (prefix in setOf("L", "u8", "u", "U")) {
            if (quote == '"') {
                val (end, text) = escapedString(source, prefixEnd, to)
                return Token(TokenType.STRING, start, end, text) to end
            }
            if (quote == '\'') {
                val end = quotedEnd(source, prefixEnd, to, '\'')
                return Token(TokenType.LITERAL, start, end, source.substring(start, end)) to end
            }
            return null
        }
        if (prefix == "R") {
            if (quote != '"') return null
            val end = rawStringEnd(source, prefixEnd, to, delimiterPrefixEnd = prefixEnd + 1)
            return Token(TokenType.STRING, start, end.first, end.second) to end.first
        }
        if (prefix in setOf("LR", "u8R", "uR", "UR")) {
            if (quote != '"') return null
            val raw = rawStringEnd(source, prefixEnd, to, prefixEnd + 1)
            return Token(TokenType.STRING, start, raw.first, raw.second) to raw.first
        }
        return null
    }

    private fun rawStringEnd(
        source: CharSequence,
        quote: Int,
        to: Int,
        delimiterPrefixEnd: Int
    ): Pair<Int, String> {
        var open = delimiterPrefixEnd
        while (open < to && source[open] != '(' && open - delimiterPrefixEnd <= 16) open++
        if (open >= to || source[open] != '(') return quotedEnd(source, quote, to, '"') to ""
        val delimiter = source.substring(delimiterPrefixEnd, open)
        val terminator = ")$delimiter\""
        val close = indexOfSequence(source, terminator, open + 1, to)
        return if (close < 0) {
            to to source.substring(open + 1, to)
        } else {
            (close + terminator.length) to source.substring(open + 1, close)
        }
    }

    private fun escapedString(source: CharSequence, quote: Int, to: Int): Pair<Int, String> {
        val value = StringBuilder()
        var i = quote + 1
        while (i < to) {
            val c = source[i]
            if (c == '"') return (i + 1) to value.toString()
            if (c != '\\' || i + 1 >= to) {
                value.append(c)
                i++
                continue
            }
            val escape = source[i + 1]
            i += 2
            when (escape) {
                'n' -> value.append('\n')
                'r' -> value.append('\r')
                't' -> value.append('\t')
                '0' -> value.append('\u0000')
                '\\', '"', '\'' -> value.append(escape)
                'x' -> {
                    var end = i
                    while (end < to && source[end].digitToIntOrNull(16) != null) end++
                    source.substring(i, end).toIntOrNull(16)?.let { value.append(it.toChar()) }
                    i = end
                }
                'u', 'U' -> {
                    var end = i
                    while (end < to && source[end].digitToIntOrNull(16) != null) end++
                    source.substring(i, end).toIntOrNull(16)?.takeIf(Character::isValidCodePoint)
                        ?.let(value::appendCodePoint)
                    i = end
                }
                '\r' -> if (i < to && source[i] == '\n') i++
                '\n' -> Unit
                else -> value.append(escape)
            }
        }
        return to to value.toString()
    }

    private fun quotedEnd(source: CharSequence, quote: Int, to: Int, delimiter: Char): Int {
        var escaped = false
        var i = quote + 1
        while (i < to) {
            val c = source[i++]
            if (escaped) escaped = false
            else if (c == '\\') escaped = true
            else if (c == delimiter) return i
        }
        return to
    }

    private fun identifierEnd(source: CharSequence, start: Int, to: Int): Int {
        var end = start + 1
        while (end < to && isIdentifierPart(source[end])) end++
        return end
    }

    private fun numberEnd(source: CharSequence, start: Int, to: Int): Int {
        var i = start + 1
        while (i < to && (isIdentifierPart(source[i]) || source[i] == '.')) i++
        return i
    }

    private fun isIdentifierStart(c: Char) = c == '_' || c == '$' || Character.isUnicodeIdentifierStart(c)
    private fun isIdentifierPart(c: Char) =
        c == '_' || c == '$' || (Character.isUnicodeIdentifierPart(c) && !Character.isIdentifierIgnorable(c))

    private val OPERATORS = listOf(
        "<=>", "->*", "...", "<<=", ">>=", "&&=", "||=", "==", "!=", "<=", ">=", "++", "--",
        "&&", "||", "->", "::", "<<", ">>", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=",
        "##"
    ).sortedByDescending(String::length)

    private fun longestOperator(source: CharSequence, at: Int, to: Int): String {
        for (operator in OPERATORS) {
            if (at + operator.length <= to && source.subSequence(at, at + operator.length).toString() == operator) {
                return operator
            }
        }
        return source[at].toString()
    }

    private fun blockCommentEnd(source: CharSequence, start: Int, to: Int): Int {
        var i = start + 2
        while (i + 1 < to) {
            if (source[i] == '*' && source[i + 1] == '/') return i + 2
            i++
        }
        return to
    }

    private fun lineCommentEnd(source: CharSequence, start: Int, to: Int): Int {
        var end = indexOf(source, '\n', start, to)
        while (end < to) {
            var previous = end - 1
            if (previous >= start && source[previous] == '\r') previous--
            if (previous < start || source[previous] != '\\') return end
            end = indexOf(source, '\n', end + 1, to)
        }
        return to
    }

    private fun indexOf(source: CharSequence, value: Char, from: Int, to: Int): Int {
        var i = from
        while (i < to && source[i] != value) i++
        return i
    }

    private fun indexOfSequence(source: CharSequence, value: String, from: Int, to: Int): Int {
        outer@ for (i in from..(to - value.length)) {
            for (j in value.indices) if (source[i + j] != value[j]) continue@outer
            return i
        }
        return -1
    }

    private fun linePrefixIsWhitespace(source: CharSequence, from: Int, offset: Int): Boolean {
        var i = offset - 1
        while (i >= from && source[i] != '\n' && source[i] != '\r') {
            if (!source[i].isWhitespace()) return false
            i--
        }
        return true
    }

    private fun directiveEnd(source: CharSequence, start: Int, to: Int): Int {
        var i = start
        while (i < to) {
            val newline = indexOf(source, '\n', i, to)
            if (newline <= i || source[newline - 1] != '\\') return newline
            i = newline + 1
        }
        return to
    }

    private enum class Access { PUBLIC, PROTECTED, PRIVATE }
    private data class Context(
        val modulePath: List<String>,
        val owner: Owner? = null,
        val access: Access = Access.PUBLIC,
        val insideFunction: Boolean = false
    )

    private class PendingDocs(
        val tokens: List<Token>,
        val markers: List<Marker>,
        val start: Int
    )

    private data class FunctionCandidate(
        val name: String,
        val nameStart: Int,
        val nameEnd: Int,
        val open: Int,
        val close: Int,
        val kind: ItemKind,
        val owner: Owner?,
        val normalizedParameters: String,
        val qualifiers: String,
        val isStatic: Boolean,
        val terminator: Int,
        val hasBody: Boolean
    )

    private data class TypeCandidate(
        val keywordIndex: Int,
        val name: Token,
        val kind: ItemKind,
        val bodyOpen: Int,
        val bodyClose: Int,
        val endIndex: Int,
        val hasBody: Boolean
    )

    private class ItemParser(
        private val source: CharSequence,
        private val languageMode: LanguageMode
    ) {
        private val tokens = lex(source)
        private val items = mutableListOf<Item>()
        private val attached = mutableSetOf<Int>()
        private val markerByOffset: Map<Int, Marker> by lazy(::allMarkers)
        private val contexts = preprocessorContexts()
        private val externalConstants = mutableSetOf<Pair<String, List<String>>>()

        fun parse(): Result {
            if (tokens.isNotEmpty()) parseScope(0, tokens.size, Context(emptyList()))
            val stray = markerByOffset.values
                .filter { it.startOffset !in attached }
                .sortedBy(Marker::startOffset)
                .map { StrayMarker(it, strayReason(it)) }
            return Result(items.sortedBy(Item::nameOffset), stray)
        }

        private fun allMarkers(): Map<Int, Marker> {
            val result = linkedMapOf<Int, Marker>()
            var i = 0
            while (i < tokens.size) {
                if (tokens[i].type != TokenType.DOC) {
                    i++
                    continue
                }
                val end = docRunEnd(i)
                docMarkers(tokens.subList(i, end + 1)).forEach { marker -> result[marker.startOffset] = marker }
                i = end + 1
            }
            return result
        }

        private fun parseScope(from: Int, to: Int, initialContext: Context) {
            var context = initialContext
            var i = from
            var pending: PendingDocs? = null
            while (i < to) {
                if (tokens[i].type == TokenType.DOC) {
                    val end = docRunEnd(i)
                    val docs = tokens.subList(i, end + 1)
                    val markers = docMarkers(docs)
                    pending = PendingDocs(docs, markers, docs.first().start)
                    i = end + 1
                    continue
                }
                if (tokens[i].type == TokenType.PREPROCESSOR) {
                    i++
                    continue
                }
                val marker = pending?.let { if (onlyWhitespace(it.tokens.last().end, tokens[i].start)) it else null }
                val activeMarkers = marker?.markers.orEmpty()
                val itemStart = marker?.start ?: tokens[i].start
                pending = null

                if (context.owner != null && i + 1 < to && tokens[i + 1].isPunct(":") &&
                    tokens[i].text in ACCESS_KEYWORDS
                ) {
                    context = context.copy(
                        access = when (tokens[i].text) {
                            "public" -> Access.PUBLIC
                            "protected" -> Access.PROTECTED
                            else -> Access.PRIVATE
                        }
                    )
                    activeMarkers.forEach { /* accounted by the final stray pass */ }
                    i += 2
                    continue
                }

                val next = parseDeclaration(i, to, context, itemStart, activeMarkers)
                if (next <= i) i++ else i = next
            }
        }

        private fun parseDeclaration(
            start: Int,
            to: Int,
            context: Context,
            itemStart: Int,
            markers: List<Marker>
        ): Int {
            var declaration = start
            val prefixStart = declaration
            if (tokens[declaration].isIdent("template")) {
                declaration++
                if (declaration < to && tokens[declaration].isPunct("<")) {
                    declaration = closingAngle(declaration, to) + 1
                }
            }
            while (declaration < to && tokens[declaration].isPunct("[")) {
                if (declaration + 1 < to && tokens[declaration + 1].isPunct("[")) {
                    declaration = matching(declaration + 1, to) + 1
                } else {
                    break
                }
            }
            if (declaration < to && tokens[declaration].isIdent("export")) declaration++
            if (declaration >= to) return to

            if (tokens[declaration].isIdent("namespace")) {
                return parseNamespace(declaration, to, context, itemStart, markers)
            }
            if (tokens[declaration].isIdent("extern") && declaration + 2 < to &&
                tokens[declaration + 1].type == TokenType.STRING &&
                tokens[declaration + 2].isPunct("{")
            ) {
                val close = matching(declaration + 2, to)
                parseScope(declaration + 3, close, context)
                active(markers, 0)
                return close + 1
            }

            findType(declaration, to)?.let { type ->
                if (type.hasBody) addType(type, context, itemStart, markers)
                if (type.hasBody) {
                    val bodyContext = Context(
                        modulePath = context.modulePath,
                        owner = Owner(
                            when (type.kind) {
                                ItemKind.STRUCT -> OwnerKind.STRUCT
                                ItemKind.UNION -> OwnerKind.UNION
                                else -> OwnerKind.CLASS
                            },
                            ownerTypeName(context, type.name.text)
                        ),
                        access = if (type.kind == ItemKind.CLASS) Access.PRIVATE else Access.PUBLIC
                    )
                    if (type.kind != ItemKind.ENUM) parseScope(type.bodyOpen + 1, type.bodyClose, bodyContext)
                    else activeMarkersInside(type.bodyOpen, type.bodyClose)
                }
                return type.endIndex + 1
            }

            val terminator = declarationTerminator(declaration, to, context)
            val function = findFunction(declaration, terminator, context)
            if (function != null && !isTestMacro(function.name)) {
                addFunction(function, context, itemStart, markers)
                return if (tokens[function.terminator].isPunct("{")) {
                    matching(function.terminator, to) + 1
                } else {
                    function.terminator + 1
                }
            }
            if (isMacroInvocation(declaration, terminator)) {
                return if (tokens[terminator].isPunct("{")) matching(terminator, to) + 1 else terminator + 1
            }

            if (isVariableScope(declaration, terminator, context)) {
                val added = addVariables(declaration, terminator, context, itemStart, markers)
                if (added) return terminator + 1
            }

            if (terminator > declaration && tokens[terminator].isPunct("{")) {
                return matching(terminator, to) + 1
            }
            return if (terminator >= declaration) terminator + 1 else prefixStart + 1
        }

        private fun parseNamespace(
            start: Int,
            to: Int,
            context: Context,
            itemStart: Int,
            markers: List<Marker>
        ): Int {
            var i = start + 1
            if (i < to && tokens[i].isIdent("inline")) i++
            val names = mutableListOf<String>()
            while (i < to && (tokens[i].type == TokenType.IDENT || tokens[i].isPunct("::"))) {
                if (tokens[i].type == TokenType.IDENT) names += tokens[i].text
                i++
            }
            if (i >= to || !tokens[i].isPunct("{")) {
                val end = declarationTerminator(start, to)
                return end + 1
            }
            val close = matching(i, to)
            val path = if (names.isEmpty()) listOf("(anonymous namespace)") else names
            parseScope(i + 1, close, context.copy(modulePath = context.modulePath + path, owner = null))
            active(markers, 0)
            return close + 1
        }

        private fun findType(start: Int, to: Int): TypeCandidate? {
            var keyword = start
            while (keyword < to && tokens[keyword].text in DECLARATION_PREFIXES) keyword++
            while (keyword < to &&
                tokens[keyword].type == TokenType.IDENT &&
                isExportMacro(tokens[keyword].text)
            ) keyword++
            if (keyword >= to || tokens[keyword].text !in TYPE_KEYWORDS) return null
            var nameIndex = keyword + 1
            if (nameIndex < to && tokens[nameIndex].isIdent("class")) nameIndex++
            if (nameIndex >= to || tokens[nameIndex].type != TokenType.IDENT) return null
            val bodyOpen = findTopLevel(nameIndex + 1, to, "{", stopAtSemicolon = true)
            val semicolon = if (bodyOpen >= 0) -1 else findTopLevel(nameIndex + 1, to, ";", stopAtSemicolon = false)
            if (bodyOpen >= 0) {
                val close = matching(bodyOpen, to)
                var end = close + 1
                while (end < to && (tokens[end].type == TokenType.IDENT || tokens[end].isPunct("*") ||
                        tokens[end].isPunct("&")) && !tokens[end].isPunct(";")
                ) end++
                end = if (end < to && tokens[end].isPunct(";")) end else close
                return TypeCandidate(
                    keyword,
                    tokens[nameIndex],
                    when (tokens[keyword].text) {
                        "struct" -> ItemKind.STRUCT
                        "union" -> ItemKind.UNION
                        "enum" -> ItemKind.ENUM
                        else -> ItemKind.CLASS
                    },
                    bodyOpen,
                    close,
                    end,
                    true
                )
            }
            if (semicolon < 0) return null
            return TypeCandidate(
                keyword,
                tokens[nameIndex],
                when (tokens[keyword].text) {
                    "struct" -> ItemKind.STRUCT
                    "union" -> ItemKind.UNION
                    "enum" -> ItemKind.ENUM
                    else -> ItemKind.CLASS
                },
                -1,
                -1,
                semicolon,
                false
            )
        }

        private fun addType(type: TypeCandidate, context: Context, itemStart: Int, markers: List<Marker>) {
            val owner = context.owner
            val fullName = ownerTypeName(context, type.name.text)
            add(
                Item(
                    kind = type.kind,
                    name = type.name.text,
                    nameOffset = type.name.start,
                    nameEndOffset = type.name.end,
                    startOffset = itemStart,
                    endOffset = tokens[type.endIndex].end,
                    namespacePath = context.modulePath,
                    ownerType = owner?.typeName,
                    isPublic = owner == null || context.access == Access.PUBLIC,
                    isStatic = containsKeyword(type.keywordIndex, type.name.startTokenIndex(), "static"),
                    isTest = isTestContext(contexts.getOrElse(type.keywordIndex) { emptyList() }),
                    conditions = contexts.getOrElse(type.keywordIndex) { emptyList() },
                    parameterTypes = "",
                    hasBody = type.hasBody,
                    declarationKey = qualify(context.modulePath, listOf(fullName)),
                    marker = attach(markers),
                    visibilityKnown = true
                )
            )
        }

        private fun findFunction(start: Int, terminator: Int, context: Context): FunctionCandidate? {
            if (terminator <= start) return null
            val topLevelParens = mutableListOf<Pair<Int, Int>>()
            var angle = 0
            var i = start
            while (i < terminator) {
                when {
                    tokens[i].isPunct("<") -> angle++
                    tokens[i].isPunct(">") && angle > 0 -> angle--
                    tokens[i].isPunct(">>") && angle > 0 -> angle = (angle - 2).coerceAtLeast(0)
                    tokens[i].isPunct("{") && angle == 0 -> i = matching(i, terminator)
                    tokens[i].isPunct("(") && angle == 0 -> {
                        val close = matching(i, terminator)
                        topLevelParens += i to close
                        i = close
                    }
                    tokens[i].isPunct("[") && angle == 0 -> i = matching(i, terminator)
                    tokens[i].isPunct("=") && angle == 0 && !(
                        i > start && tokens[i - 1].isIdent("operator")
                    ) -> break
                }
                i++
            }
            val pair = topLevelParens.firstOrNull { (open, close) ->
                !isPointerDeclarator(start, open) &&
                    callableName(start, open, context) != null &&
                    validFunctionTail(close + 1, terminator)
            } ?: return null
            var open = pair.first
            var close = pair.second
            val operatorIndex = (start until open).lastOrNull { tokens[it].isIdent("operator") }
            if (operatorIndex != null && open == operatorIndex + 1) {
                val symbolClose = matching(open, terminator)
                if (symbolClose + 1 < terminator && tokens[symbolClose + 1].isPunct("(")) {
                    open = symbolClose + 1
                    close = matching(open, terminator)
                }
            } else if (operatorIndex != null && operatorIndex + 1 < terminator &&
                tokens[operatorIndex + 1].isPunct("[")
            ) {
                val bracketClose = matching(operatorIndex + 1, terminator)
                if (bracketClose + 1 < terminator && tokens[bracketClose + 1].isPunct("(")) {
                    open = bracketClose + 1
                    close = matching(open, terminator)
                }
            }
            if (isLikelyMacro(start, open)) return null
            val named = callableName(start, open, context) ?: return null
            val normalized = normalizedParameters(open + 1, close)
            val qualifiers = functionQualifiers(close + 1, terminator)
            return FunctionCandidate(
                named.name,
                tokens[named.start].start,
                tokens[named.end - 1].end,
                open,
                close,
                functionKind(named.name, named.owner, context),
                named.owner,
                normalized,
                qualifiers,
                containsKeyword(start, open, "static"),
                terminator,
                tokens[terminator].isPunct("{") ||
                    containsKeyword(close + 1, terminator, "default") ||
                    containsKeyword(close + 1, terminator, "delete")
            )
        }

        private data class CallableName(val name: String, val start: Int, val end: Int, val owner: Owner?)

        private fun callableName(start: Int, open: Int, context: Context): CallableName? {
            var operator = -1
            var i = start
            while (i < open) {
                if (tokens[i].isIdent("operator")) operator = i
                i++
            }
            if (operator >= 0) {
                val end = open
                val name = renderTokens(operator, end).replace(Regex("\\s+"), "")
                    .replace("operatornew", "operator new ")
                    .replace("operatordelete", "operator delete ")
                    .replace("operatorbool", "operator bool")
                    .trim()
                val qualifiers = qualifiedSegments(start, operator)
                return CallableName(
                    name,
                    operator,
                    end,
                    ownerFromQualified(qualifiers, context)
                )
            }
            var end = open
            while (end > start && tokens[end - 1].isPunct("&")) end--
            var nameEnd = end
            if (nameEnd > start && tokens[nameEnd - 1].isPunct(">")) {
                var k = nameEnd - 1
                var depth = 0
                while (k >= start) {
                    if (tokens[k].isPunct(">") || tokens[k].isPunct(">>")) depth++
                    if (tokens[k].isPunct("<")) depth--
                    if (depth == 0) break
                    k--
                }
                if (k > start) nameEnd = k
            }
            val identifier = (start until nameEnd).lastOrNull { tokens[it].type == TokenType.IDENT }
                ?: return null
            if (tokens[identifier].text in NON_FUNCTION_NAME_KEYWORDS ||
                tokens[identifier].text in TYPE_NAME_KEYWORDS
            ) return null
            val destructor = identifier > start && tokens[identifier - 1].isPunct("~")
            val qualifiers = qualifiedSegments(start, if (destructor) identifier - 1 else identifier)
            return CallableName(
                if (destructor) "~${tokens[identifier].text}" else tokens[identifier].text,
                if (destructor) identifier - 1 else identifier,
                identifier + 1,
                ownerFromQualified(qualifiers, context)
            )
        }

        private fun qualifiedSegments(start: Int, nameStart: Int): List<String> {
            if (nameStart <= start || !tokens[nameStart - 1].isPunct("::")) return emptyList()
            val names = mutableListOf<String>()
            var i = nameStart - 2
            while (i >= start) {
                if (tokens[i].isPunct(">")) {
                    i = closingAngleBackward(i, start)
                    if (i > start) i--
                }
                if (tokens[i].type != TokenType.IDENT) break
                names += tokens[i].text
                if (i > start && tokens[i - 1].isPunct("::")) i -= 2 else break
            }
            return names.asReversed()
        }

        private fun ownerFromQualified(segments: List<String>, context: Context): Owner? {
            if (context.owner != null && segments.isEmpty()) return context.owner
            if (segments.isEmpty()) return null
            val typeName = segments.joinToString("::")
            return Owner(OwnerKind.CLASS, typeName)
        }

        private fun functionKind(name: String, owner: Owner?, context: Context): ItemKind {
            val contextType = owner?.typeName?.substringAfterLast("::")
            return when {
                name.startsWith("~") -> ItemKind.DESTRUCTOR
                name == contextType || (context.owner?.typeName?.substringAfterLast("::") == name) ->
                    ItemKind.CONSTRUCTOR
                owner != null || context.owner != null -> ItemKind.METHOD
                else -> ItemKind.FUNCTION
            }
        }

        private fun isPointerDeclarator(start: Int, open: Int): Boolean {
            val close = matching(open, tokens.size)
            if (close > open &&
                close + 1 < tokens.size &&
                tokens[close + 1].isPunct("(") &&
                (open + 1 until close).any { tokens[it].isPunct("*") || tokens[it].isPunct("&") }
            ) return true
            var i = start
            while (i < open) {
                if (tokens[i].isPunct("(")) {
                    val close = matching(i, open)
                    if (close > i && close < open &&
                        (i + 1 until close).any { tokens[it].isPunct("*") || tokens[it].isPunct("&") }
                    ) return true
                    i = close
                }
                i++
            }
            return false
        }

        private fun isExportMacro(name: String): Boolean =
            name.length >= 2 &&
                name.any(Char::isUpperCase) &&
                name.all { it.isUpperCase() || it.isDigit() || it == '_' }

        private fun validFunctionTail(after: Int, terminator: Int): Boolean {
            var i = after
            while (i < terminator) {
                val token = tokens[i]
                if (token.isPunct("(") || token.isPunct("[") || token.isPunct("{")) i = matching(i, terminator)
                else if (token.isPunct(":") && i + 1 < terminator) return true
                i++
            }
            return tokens.getOrNull(terminator)?.let { it.isPunct("{") || it.isPunct(";") } == true
        }

        private fun addFunction(
            function: FunctionCandidate,
            context: Context,
            itemStart: Int,
            markers: List<Marker>
        ) {
            val owner = function.owner
            val base = functionPath(module = context.modulePath, owner = owner, name = function.name)
            val key = "$base(${function.normalizedParameters})" + function.qualifiers.let { if (it.isEmpty()) "" else " $it" }
            val inClass = context.owner != null
            val internalLinkage = owner == null &&
                (function.isStatic || isAnonymousNamespace(context.modulePath))
            add(
                Item(
                    kind = function.kind,
                    name = function.name,
                    nameOffset = function.nameStart,
                    nameEndOffset = function.nameEnd,
                    startOffset = itemStart,
                    endOffset = tokens[function.terminator].let { if (it.isPunct("{")) tokens[matching(function.terminator, tokens.size)].end else it.end },
                    namespacePath = context.modulePath,
                    ownerType = owner?.typeName,
                    isPublic = when {
                        owner == null -> !internalLinkage
                        inClass -> context.access == Access.PUBLIC
                        else -> true
                    },
                    isStatic = function.isStatic,
                    isTest = isTestContext(contexts.getOrElse(tokens.indexOfFirst { it.start == function.nameStart }) { emptyList() }),
                    conditions = contexts.getOrElse(tokens.indexOfFirst { it.start == function.nameStart }) { emptyList() },
                    parameterTypes = function.normalizedParameters,
                    hasBody = function.hasBody,
                    declarationKey = key,
                    marker = attach(markers),
                    visibilityKnown = owner == null || inClass,
                    isInternalLinkage = internalLinkage
                )
            )
        }

        private fun addVariables(
            start: Int,
            terminator: Int,
            context: Context,
            itemStart: Int,
            markers: List<Marker>
        ): Boolean {
            if (start >= terminator || tokens[start].isIdent("typedef") ||
                tokens[start].isIdent("using") || tokens[start].isIdent("static_assert")
            ) return false
            val pieces = commaPieces(start, terminator)
            val variables = pieces.mapNotNull { range -> variableName(start, range.first, range.last + 1) }
            if (variables.isEmpty()) return false
            val specifierEnd = sharedDeclarationSpecifierEnd(start, indexOfToken(variables.first()))
            if (context.owner != null && !containsKeyword(start, specifierEnd, "static")) return false
            val hasConstSpecifier = containsTopLevelKeyword(start, specifierEnd, "const")
            val hasConstexprSpecifier = containsTopLevelKeyword(start, specifierEnd, "constexpr")
            val hasExplicitExtern = containsTopLevelKeyword(start, specifierEnd, "extern")
            variables.forEachIndexed { index, name ->
                val marker = if (index == 0) attach(markers) else markers.firstOrNull()
                val owner = context.owner ?: variableOwner(pieces[index].first, indexOfToken(name))
                val key = variablePath(context.modulePath, owner, name.text)
                val conditions = contexts.getOrElse(indexOfToken(name)) { emptyList() }
                val externalIdentity = key to conditions
                val linkedByPriorExtern = (hasConstSpecifier || hasConstexprSpecifier) &&
                    !hasExplicitExtern &&
                    externalIdentity in externalConstants
                val internalLinkage = !linkedByPriorExtern && owner == null && namespaceVariableHasInternalLinkage(
                    start,
                    specifierEnd,
                    context.modulePath
                )
                if (hasExplicitExtern && (hasConstSpecifier || hasConstexprSpecifier)) {
                    externalConstants += externalIdentity
                }
                items += Item(
                    kind = if (hasConstSpecifier || hasConstexprSpecifier
                    ) ItemKind.CONSTANT else ItemKind.VARIABLE,
                    name = name.text,
                    nameOffset = name.start,
                    nameEndOffset = name.end,
                    startOffset = itemStart,
                    endOffset = tokens[terminator].end,
                    namespacePath = context.modulePath,
                    ownerType = owner?.typeName,
                    isPublic = when {
                        owner == null -> !internalLinkage
                        context.owner != null -> context.access == Access.PUBLIC
                        else -> true
                    },
                    isStatic = owner != null || containsTopLevelKeyword(start, specifierEnd, "static"),
                    isTest = isTestContext(contexts.getOrElse(indexOfToken(name)) { emptyList() }),
                    conditions = conditions,
                    parameterTypes = "",
                    hasBody = false,
                    declarationKey = key,
                    marker = marker,
                    visibilityKnown = owner == null || context.owner != null,
                    isInternalLinkage = internalLinkage,
                    hasExplicitExtern = hasExplicitExtern || linkedByPriorExtern
                )
            }
            return true
        }

        private fun namespaceVariableHasInternalLinkage(
            start: Int,
            terminator: Int,
            modulePath: List<String>
        ): Boolean {
            if (containsTopLevelKeyword(start, terminator, "static") || isAnonymousNamespace(modulePath)) return true
            if (containsTopLevelKeyword(start, terminator, "extern") ||
                containsTopLevelKeyword(start, terminator, "inline")
            ) {
                return false
            }
            if (languageMode == LanguageMode.C) return false
            return containsTopLevelKeyword(start, terminator, "constexpr") ||
                (containsTopLevelKeyword(start, terminator, "const") &&
                    !containsTopLevelKeyword(start, terminator, "volatile"))
        }

        private fun variableName(declarationStart: Int, pieceStart: Int, pieceEnd: Int): Token? {
            for (i in pieceStart until pieceEnd) {
                if (!tokens[i].isPunct("(")) continue
                val close = matching(i, pieceEnd)
                val pointerName = (i + 1 until close).firstOrNull {
                    tokens[it].type == TokenType.IDENT &&
                        (i + 1 until it).any { index -> tokens[index].isPunct("*") || tokens[index].isPunct("&") }
                }
                if (pointerName != null) return tokens[pointerName]
            }
            var end = pieceEnd
            while (end > pieceStart) {
                if (tokens[end - 1].isPunct("=") || tokens[end - 1].isPunct("{")) break
                end++
                if (end >= pieceEnd) break
            }
            var i = pieceStart
            var lastTopLevelIdentifier: Token? = null
            var nesting = 0
            while (i < pieceEnd) {
                val token = tokens[i]
                when {
                    token.isPunct("<") || token.isPunct("(") || token.isPunct("[") -> nesting++
                    token.isPunct(">") || token.isPunct(")") || token.isPunct("]") -> if (nesting > 0) nesting--
                    token.isPunct("=") || token.isPunct("{") -> if (nesting == 0) break
                }
                if (token.type == TokenType.IDENT && nesting == 0 &&
                    token.text !in VARIABLE_IGNORED_NAMES
                ) {
                    lastTopLevelIdentifier = token
                }
                i++
            }
            if (lastTopLevelIdentifier == null && pieceStart != declarationStart) {
                return variableName(declarationStart, declarationStart, pieceEnd)
            }
            return lastTopLevelIdentifier
        }

        private fun variableOwner(pieceStart: Int, nameIndex: Int): Owner? {
            if (nameIndex <= pieceStart || !tokens[nameIndex - 1].isPunct("::")) return null
            val segments = qualifiedSegments(pieceStart, nameIndex)
            if (segments.isEmpty()) return null
            return Owner(OwnerKind.CLASS, segments.joinToString("::"))
        }

        private fun commaPieces(from: Int, to: Int): List<IntRange> {
            val result = mutableListOf<IntRange>()
            var part = from
            var i = from
            while (i < to) {
                val token = tokens[i]
                if (isOpen(token)) {
                    i = matching(i, to)
                } else if (token.isPunct(",")) {
                    result += part until i
                    part = i + 1
                }
                i++
            }
            if (part < to) result += part until to
            return result
        }

        private fun normalizedParameters(from: Int, to: Int): String {
            val pieces = mutableListOf<String>()
            var part = from
            var i = from
            while (i <= to) {
                if (i == to || tokens[i].isPunct(",")) {
                    if (part < i) pieces += normalizeParameter(part, i)
                    part = i + 1
                } else if (isOpen(tokens[i])) {
                    i = matching(i, to)
                }
                i++
            }
            return pieces.filter { it.isNotEmpty() && it != "void" }.joinToString(",")
        }

        private fun normalizeParameter(from: Int, to: Int): String {
            var end = to
            var depth = 0
            var i = from
            while (i < end) {
                when {
                    isOpen(tokens[i]) -> {
                        depth++
                        i = matching(i, end)
                    }
                    tokens[i].isPunct("=") && depth == 0 -> {
                        end = i
                        break
                    }
                }
                i++
            }
            val arrayOpen = (from until end).firstOrNull { tokens[it].isPunct("[") }
            if (arrayOpen != null) {
                val name = (from until arrayOpen).lastOrNull { tokens[it].type == TokenType.IDENT }
                if (name != null && tokens[name].text !in TYPE_NAME_KEYWORDS) {
                    val base = normalizeTypeText(renderTokens(from, name))
                    return if (base.isEmpty()) "*" else "$base*"
                }
            }
            while (end > from && tokens[end - 1].isPunct("]")) end--
            var name = -1
            if (end > from && tokens[end - 1].type == TokenType.IDENT &&
                tokens[end - 1].text !in TYPE_NAME_KEYWORDS &&
                tokens[end - 1].text !in DECLARATOR_QUALIFIER_KEYWORDS
            ) {
                if (end - from > 1) {
                    val preceding = tokens[end - 2]
                    val precedingIdentifiesName = when {
                        preceding.isIdent("const") || preceding.isIdent("volatile") ->
                            (from until end - 2).any { tokens[it].text !in DECLARATION_PREFIXES }
                        preceding.text in setOf("class", "struct", "union", "enum", "typename") ->
                            false
                        preceding.type == TokenType.IDENT -> true
                        else -> preceding.isPunct("*") ||
                            preceding.isPunct("&") || preceding.isPunct("&&") || preceding.isPunct(">") ||
                            preceding.isPunct("]") || preceding.isPunct(")")
                    }
                    if (precedingIdentifiesName) name = end - 1
                }
            }
            if (name >= 0) end = name
            return normalizeTypeText(renderNormalizedType(from, end))
        }

        private fun renderNormalizedType(from: Int, to: Int): String {
            val topLevelCv = mutableListOf<Int>()
            val topLevelPointers = mutableListOf<Int>()
            var hasTopLevelReference = false
            var depth = 0
            var angle = 0
            var i = from
            while (i < to) {
                val token = tokens[i]
                if (depth == 0 && angle == 0) {
                    if (token.isIdent("const") || token.isIdent("volatile")) topLevelCv += i
                    if (token.isPunct("*")) topLevelPointers += i
                    if (token.isPunct("&") || token.isPunct("&&")) hasTopLevelReference = true
                }
                if (depth == 0) {
                    if (token.isPunct("<")) angle++
                    else if (token.isPunct(">") && angle > 0) angle--
                    else if (token.isPunct(">>") && angle > 0) angle = (angle - 2).coerceAtLeast(0)
                }
                if (isOpen(token)) {
                    depth++
                    i++
                    continue
                }
                if (token.isPunct(")") || token.isPunct("]") || token.isPunct("}")) {
                    depth--
                }
                i++
            }
            val removed = when {
                hasTopLevelReference -> emptySet()
                topLevelPointers.isEmpty() -> topLevelCv.toSet()
                else -> topLevelCv.filter { it > topLevelPointers.last() }.toSet()
            }
            if (removed.isEmpty()) return renderTokens(from, to)
            return (from until to)
                .filterNot(removed::contains)
                .joinToString(" ") { tokens[it].text }
        }

        private fun normalizeTypeText(text: String): String = text
            .trim()
            .replace(Regex("\\s*::\\s*"), "::")
            .replace(Regex("\\s*,\\s*"), ",")
            .replace(Regex("\\s*<\\s*"), "<")
            .replace(Regex("\\s*>\\s*"), ">")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("\\s*([*&])\\s*"), "$1")
            .replace("... ", "...")

        private fun functionQualifiers(from: Int, to: Int): String {
            val parts = mutableListOf<String>()
            var i = from
            while (i < to) {
                when {
                    tokens[i].text in setOf("const", "volatile", "noexcept", "override", "final") ->
                        parts += tokens[i].text.also { if (it == "noexcept" && i + 1 < to && tokens[i + 1].isPunct("(")) i = matching(i + 1, to) }
                    tokens[i].isPunct("&") || tokens[i].isPunct("&&") -> parts += tokens[i].text
                }
                i++
            }
            return parts.joinToString(" ")
        }

        private fun declarationTerminator(start: Int, to: Int, context: Context? = null): Int {
            var angle = 0
            var i = start
            while (i < to) {
                val token = tokens[i]
                when {
                    token.isPunct("<") -> angle++
                    token.isPunct(">") && angle > 0 -> angle--
                    token.isPunct(">>") && angle > 0 -> angle = (angle - 2).coerceAtLeast(0)
                    token.isPunct("(") || token.isPunct("[") -> i = matching(i, to)
                    angle == 0 && token.isPunct("{") -> {
                        if (context != null && isFunctionBodyBrace(start, i, context)) return i
                        i = matching(i, to)
                    }
                    angle == 0 && token.isPunct(";") -> return i
                    angle == 0 && token.type == TokenType.PREPROCESSOR -> return i.coerceAtMost(to - 1)
                }
                i++
            }
            return (to - 1).coerceAtLeast(start)
        }

        private fun declarationSpecifierEnd(start: Int, to: Int): Int {
            var angle = 0
            var i = start
            while (i < to) {
                when {
                    tokens[i].isPunct("<") -> angle++
                    tokens[i].isPunct(">") && angle > 0 -> angle--
                    tokens[i].isPunct(">>") && angle > 0 -> angle = (angle - 2).coerceAtLeast(0)
                    angle == 0 && (tokens[i].isPunct("=") || tokens[i].isPunct("{")) -> return i
                    angle == 0 && (tokens[i].isPunct("(") || tokens[i].isPunct("[")) ->
                        i = matching(i, to)
                }
                i++
            }
            return to
        }

        private fun sharedDeclarationSpecifierEnd(start: Int, firstDeclaratorName: Int): Int {
            var angle = 0
            var i = start
            while (i < firstDeclaratorName) {
                when {
                    tokens[i].isPunct("<") -> angle++
                    tokens[i].isPunct(">") && angle > 0 -> angle--
                    tokens[i].isPunct(">>") && angle > 0 -> angle = (angle - 2).coerceAtLeast(0)
                    angle == 0 && (tokens[i].isPunct("*") ||
                        tokens[i].isPunct("&") || tokens[i].isPunct("&&")) -> return i
                    angle == 0 && tokens[i].isPunct("(") -> {
                        val typeExpression =
                            i > start && tokens[i - 1].text in DECLARATION_TYPE_EXPRESSION_NAMES
                        if (!typeExpression) return i
                        i = matching(i, firstDeclaratorName)
                    }
                    angle == 0 && tokens[i].isPunct("[") -> i = matching(i, firstDeclaratorName)
                }
                i++
            }
            return firstDeclaratorName
        }

        private fun isFunctionBodyBrace(start: Int, brace: Int, context: Context): Boolean {
            var angle = 0
            var i = start
            while (i < brace) {
                when {
                    tokens[i].isPunct("<") -> angle++
                    tokens[i].isPunct(">") && angle > 0 -> angle--
                    tokens[i].isPunct(">>") && angle > 0 -> angle = (angle - 2).coerceAtLeast(0)
                    angle == 0 && tokens[i].isPunct("=") -> return false
                    angle == 0 && tokens[i].isPunct("(") -> {
                        val close = matching(i, brace)
                        if (close < brace &&
                            !isPointerDeclarator(start, i) &&
                            callableName(start, i, context) != null
                        ) {
                            val initializerColon = (close + 1 until brace).firstOrNull {
                                tokens[it].isPunct(":")
                            }
                            if (initializerColon == null) return true
                            val previous = tokens.getOrNull(brace - 1)
                            return previous?.let {
                                it.isPunct(")") || it.isPunct("}") || it.isPunct("]")
                            } == true
                        }
                        i = close
                    }
                    isOpen(tokens[i]) && angle == 0 -> i = matching(i, brace)
                }
                i++
            }
            return false
        }

        private fun isVariableScope(start: Int, end: Int, context: Context): Boolean {
            if (context.insideFunction) return false
            val declarationEnd = declarationSpecifierEnd(start, end)
            if (containsKeyword(start, declarationEnd, "return") ||
                containsKeyword(start, declarationEnd, "using")
            ) return false
            return context.owner == null || containsKeyword(start, end, "static")
        }

        private fun isLikelyMacro(start: Int, open: Int): Boolean {
            if (open <= start || open - start != 1) return false
            val name = tokens[start]
            return isTestMacro(name.text) || (name.type == TokenType.IDENT && name.text.any(Char::isUpperCase) &&
                name.text.all { it.isUpperCase() || it.isDigit() || it == '_' })
        }

        private fun isMacroInvocation(start: Int, terminator: Int): Boolean {
            var i = start
            while (i < terminator && tokens[i].type == TokenType.IDENT) {
                i++
                if (i < terminator && tokens[i].isPunct("(")) {
                    val close = matching(i, terminator)
                    return close + 1 == terminator && i == start + 1
                }
            }
            return false
        }

        private fun isTestMacro(name: String): Boolean =
            name in TEST_MACROS || name.startsWith("TEST_") || name.startsWith("GTEST_") ||
                name in setOf("BENCHMARK", "BENCHMARK_F", "CATCH_TEST_CASE")

        private fun attach(markers: List<Marker>): Marker? {
            val marker = markers.firstOrNull() ?: return null
            attached += marker.startOffset
            return marker
        }

        private fun active(markers: List<Marker>, ignored: Int) {
            if (ignored == 0) markers.forEach { /* reported as stray unless it attached to a nested item */ }
        }

        private fun activeMarkersInside(from: Int, to: Int) {
            var i = from
            while (i < to) {
                if (tokens[i].type == TokenType.DOC) docMarkers(listOf(tokens[i]))
                i++
            }
        }

        private fun strayReason(marker: Marker): String {
            val position = marker.startOffset
            val token = tokens.lastOrNull { it.end <= position && it.type != TokenType.DOC }
            return when {
                token?.isPunct("{") == true -> "Requirements marker is not attached to a supported C/C++ declaration in this body"
                else -> "Requirements marker is not attached to a traced C/C++ item " +
                    "(function, class, struct, union, enum, or namespace/static variable)"
            }
        }

        private fun docRunEnd(from: Int): Int {
            var end = from
            while (end + 1 < tokens.size && tokens[end + 1].type == TokenType.DOC &&
                onlyWhitespace(tokens[end].end, tokens[end + 1].start)
            ) end++
            return end
        }

        private fun docMarkers(docs: List<Token>): List<Marker> {
            if (docs.isEmpty()) return emptyList()
            val text = StringBuilder()
            val offsets = mutableListOf<Int>()
            docs.forEachIndexed { index, doc ->
                val content = doc.text.toCharArray()
                if (index == 0 || source[doc.start + 1] == '*') {
                    var lineStart = true
                    content.indices.forEach { k ->
                        when {
                            content[k] == '\n' -> lineStart = true
                            lineStart && content[k] == '*' -> {
                                content[k] = ' '
                                lineStart = false
                            }
                            !content[k].isWhitespace() -> lineStart = false
                        }
                    }
                }
                content.indices.forEach { k ->
                    text.append(content[k])
                    offsets += doc.contentStart + k
                }
                text.append('\n')
                offsets += doc.end
            }
            return DOC_TAG_PATTERN.findAll(text).map { match ->
                val tagStart = match.range.last + 1 - DOC_TAG.length
                var position = match.range.last + 1
                while (position < text.length && (text[position] == ' ' || text[position] == '\t')) position++
                val markerStart = offsets.getOrElse(tagStart) { docs.first().start }
                if (position >= text.length || text[position] != '(') {
                    val end = offsets.getOrElse(match.range.last) { markerStart } + 1
                    return@map emptyMarker(markerStart, end, null)
                        .copy(edits = MarkerEdits(emptyMap(), null, null, end, false))
                }
                val argumentTokens = lex(text, position, text.length)
                if (argumentTokens.isEmpty()) return@map emptyMarker(markerStart, markerStart + DOC_TAG.length, null)
                val close = matchingIn(argumentTokens, 0)
                val closed = argumentTokens[close].isPunct(")")
                val endPosition = if (closed) argumentTokens[close].end else text.length
                val markerEnd = offsets.getOrElse((endPosition - 1).coerceAtLeast(tagStart)) { docs.last().end } + 1
                parseMarkerArguments(
                    markerStart,
                    markerEnd,
                    argumentTokens.subList(1, if (closed) close else argumentTokens.size),
                    { offsets.getOrElse(it.coerceAtMost(offsets.lastIndex), { docs.last().end }) },
                    if (closed) emptyList() else listOf(Problem("Unterminated @requirements(...) argument list", markerStart, markerEnd)),
                    if (closed) offsets.getOrElse(argumentTokens.first().end, { markerEnd }) else null
                )
            }.toList()
        }

        private fun allMarkerStarts(): Set<Int> = markerByOffset.keys

        private fun add(item: Item) {
            items += item
        }

        private fun indexOfToken(token: Token): Int = tokens.indexOfFirst { it.start == token.start }
        private fun Token.startTokenIndex(): Int = indexOfToken(this)

        private fun preprocessorContexts(): List<List<String>> {
            val result = ArrayList<List<String>>(tokens.size)
            val stack = mutableListOf<Frame>()
            tokens.forEach { token ->
                if (token.type == TokenType.PREPROCESSOR) {
                    val directive = token.text.drop(1).trimStart()
                    val command = directive.takeWhile { !it.isWhitespace() }
                    val expression = directive.drop(command.length).trim()
                    when (command) {
                        "if" -> stack += Frame("($expression)", "($expression)")
                        "ifdef" -> stack += Frame("defined($expression)", "defined($expression)")
                        "ifndef" -> stack += Frame("!defined($expression)", "defined($expression)")
                        "elif", "elifdef" -> {
                            val value = if (command == "elifdef") "defined($expression)" else "($expression)"
                            if (stack.isNotEmpty()) stack[stack.lastIndex] = stack.last().copy(current = value)
                        }
                        "else" -> if (stack.isNotEmpty()) {
                            stack[stack.lastIndex] = stack.last().copy(current = "!${stack.last().base}")
                        }
                        "endif" -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
                    }
                }
                result += stack.map(Frame::current)
            }
            return result
        }

        private data class Frame(val current: String, val base: String)

        private fun matching(open: Int, to: Int): Int = matchingIn(tokens, open, to)
        private fun closingAngle(open: Int, to: Int): Int {
            var depth = 0
            var i = open
            while (i < to) {
                if (tokens[i].isPunct("<")) depth++
                if (tokens[i].isPunct(">")) {
                    depth--
                    if (depth <= 0) return i
                }
                if (tokens[i].isPunct(">>") && depth > 0) {
                    depth -= 2
                    if (depth <= 0) return i
                }
                i++
            }
            return (to - 1).coerceAtLeast(open)
        }

        private fun closingAngleBackward(close: Int, from: Int): Int {
            var depth = 0
            var i = close
            while (i >= from) {
                if (tokens[i].isPunct(">") || tokens[i].isPunct(">>")) depth++
                if (tokens[i].isPunct("<")) {
                    depth--
                    if (depth <= 0) return i
                }
                i--
            }
            return from
        }

        private fun findTopLevel(from: Int, to: Int, value: String, stopAtSemicolon: Boolean): Int {
            var i = from
            var angle = 0
            while (i < to) {
                val token = tokens[i]
                when {
                    token.isPunct("<") -> angle++
                    token.isPunct(">") && angle > 0 -> angle--
                    angle == 0 && token.isPunct(value) -> return i
                    stopAtSemicolon && angle == 0 && token.isPunct(";") -> return -1
                    isOpen(token) -> i = matching(i, to)
                }
                i++
            }
            return -1
        }

        private fun renderTokens(from: Int, to: Int): String =
            if (to <= from) "" else source.subSequence(tokens[from].start, tokens[to - 1].end).toString()

        private fun ownerTypeName(context: Context, leaf: String): String {
            val owner = context.owner ?: return leaf
            return if (owner.typeName.endsWith("::$leaf")) owner.typeName else "${owner.typeName}::$leaf"
        }

        private fun functionPath(module: List<String>, owner: Owner?, name: String): String =
            qualify(module, listOfNotNull(owner?.typeName, name))

        private fun variablePath(module: List<String>, owner: Owner?, name: String): String =
            functionPath(module, owner, name)

        private fun qualify(module: List<String>, tail: List<String>): String {
            val joinedTail = tail.joinToString("::")
            if (joinedTail.isEmpty()) return module.joinToString("::")
            if (module.isEmpty()) return joinedTail
            return if (joinedTail == module.joinToString("::") ||
                joinedTail.startsWith(module.joinToString("::") + "::")
            ) joinedTail else (module + tail).joinToString("::")
        }

        private fun containsKeyword(from: Int, to: Int, keyword: String): Boolean =
            (from until to).any { tokens[it].isIdent(keyword) }

        private fun containsTopLevelKeyword(from: Int, to: Int, keyword: String): Boolean {
            var depth = 0
            var angle = 0
            var i = from
            while (i < to) {
                val token = tokens[i]
                if (depth == 0 && angle == 0 && token.isIdent(keyword)) return true
                if (token.isPunct("<")) angle++
                else if (token.isPunct(">") && angle > 0) angle--
                else if (token.isPunct(">>") && angle > 0) angle = (angle - 2).coerceAtLeast(0)
                else if (isOpen(token)) {
                    depth++
                } else if (token.isPunct(")") || token.isPunct("]") || token.isPunct("}")) {
                    depth--
                }
                i++
            }
            return false
        }

        private fun isTestContext(context: List<String>) = context.any { "test" in it.lowercase() }
        private fun isAnonymousNamespace(path: List<String>) = "(anonymous namespace)" in path
        private fun onlyWhitespace(from: Int, to: Int): Boolean =
            from >= to || (from until to).all { source[it].isWhitespace() }
    }

    private fun emptyMarker(start: Int, end: Int, problem: String?): Marker =
        Marker(
            MarkerSyntax.DOC_COMMENT,
            start,
            end,
            emptyList(),
            emptyList(),
            "",
            "",
            listOfNotNull(problem?.let { Problem(it, start, end) })
        )

    private fun parseMarkerArguments(
        markerStart: Int,
        markerEnd: Int,
        arguments: List<Token>,
        offset: (Int) -> Int,
        initialProblems: List<Problem>,
        argumentsStart: Int?
    ): Marker {
        val problems = initialProblems.toMutableList()
        val values = linkedMapOf<String, List<String>>()
        val spans = linkedMapOf<String, Span>()
        val positional = mutableListOf<String>()
        var positionalSpan: Span? = null
        var keyed = false
        var lastArgument: Token? = null

        fun span(first: Token, last: Token) = Span(offset(first.start), offset((last.end - 1).coerceAtLeast(first.start)) + 1)
        fun nextArgument(from: Int): Int {
            var i = from
            while (i < arguments.size && !arguments[i].isPunct(",")) {
                if (isOpen(arguments[i])) i = matchingIn(arguments, i)
                i++
            }
            return i
        }
        fun problem(message: String, token: Token) {
            problems += Problem(message, offset(token.start), offset((token.end - 1).coerceAtLeast(token.start)) + 1)
        }

        var i = 0
        while (i < arguments.size) {
            val token = arguments[i]
            lastArgument = token
            if (token.type == TokenType.STRING) {
                if (keyed) problem("Positional requirement IDs must come before key = value arguments", token)
                else {
                    positional += token.text
                    val current = span(token, token)
                    positionalSpan = Span(positionalSpan?.start ?: current.start, current.end)
                }
                i++
            } else if (token.type == TokenType.IDENT && i + 1 < arguments.size &&
                arguments[i + 1].isPunct("=")
            ) {
                val key = token.text
                val value = arguments.getOrNull(i + 2)
                if (key !in SUPPORTED_KEYS) {
                    problem(unknownKeyMessage(key), token)
                    i = nextArgument(i)
                } else if (value == null) {
                    problem("Expected '$key = \"...\"'", token)
                    i = nextArgument(i)
                } else {
                    val duplicate = key in values || (key == "value" && positional.isNotEmpty())
                    if (duplicate) problem("Duplicate requirements key '$key'", token)
                    keyed = true
                    val valueEnd = if (value.isPunct("[")) matchingIn(arguments, i + 2)
                    else (nextArgument(i + 2) - 1).coerceAtLeast(i + 2)
                    spans.putIfAbsent(key, span(value, arguments[valueEnd]))
                    val parsed = when {
                        value.type == TokenType.STRING -> listOf(value.text)
                        value.isPunct("[") && key in LIST_KEYS -> {
                            val close = matchingIn(arguments, i + 2)
                            val entries = mutableListOf<String>()
                            for (k in i + 3 until close) {
                                val entry = arguments[k]
                                if (entry.type == TokenType.STRING) entries += entry.text
                                else if (!entry.isPunct(",")) problem("'$key' entries must be string literals", entry)
                            }
                            i = close - 2
                            entries
                        }
                        value.isPunct("[") -> {
                            problem("'$key' takes a single string literal", value)
                            i = matchingIn(arguments, i + 2) - 2
                            null
                        }
                        else -> {
                            problem(
                                if (key in LIST_KEYS) "'$key' must be a string literal or an array of string literals"
                                else "'$key' must be a string literal",
                                value
                            )
                            null
                        }
                    }
                    if (parsed != null && !duplicate) values[key] = parsed
                    i += 3
                }
            } else {
                problem("Expected a requirement ID string or a key = value argument", token)
                i = nextArgument(i)
            }
            if (i < arguments.size) {
                if (arguments[i].isPunct(",")) i++
                else {
                    problem("Expected ',' between requirements arguments", arguments[i])
                    i = nextArgument(i) + 1
                }
            }
        }
        fun list(key: String) = values[key].orEmpty().map(String::trim).filter(String::isNotEmpty)
        val lastToken = arguments.lastOrNull { !it.isPunct(",") }
        return Marker(
            MarkerSyntax.DOC_COMMENT,
            markerStart,
            markerEnd,
            (positional.map(String::trim).filter(String::isNotEmpty) + list("value")).distinct(),
            list("jira_urls").distinct(),
            values["description"]?.firstOrNull()?.trim().orEmpty(),
            values["classification"]?.firstOrNull()?.trim().orEmpty(),
            problems,
            argumentsStart?.let {
                MarkerEdits(
                    spans,
                    positionalSpan,
                    lastArgument?.let { token -> offset(token.start) },
                    lastToken?.let { token -> offset((token.end - 1).coerceAtLeast(token.start)) + 1 } ?: it,
                    true
                )
            }
        )
    }

    private fun unknownKeyMessage(key: String) = when (key) {
        "jiraUrls" -> "Unknown requirements key 'jiraUrls'; use 'jira_urls' in C/C++"
        "level" -> "'level' is not supported in C/C++ markers; use 'classification'"
        else -> "Unknown requirements key '$key'; expected ${SUPPORTED_KEYS.joinToString(", ")}"
    }

    private fun matchingIn(tokens: List<Token>, open: Int, to: Int = tokens.size): Int {
        var depth = 0
        var i = open
        while (i < to) {
            if (isOpen(tokens[i])) depth++
            else if (tokens[i].isPunct(")") || tokens[i].isPunct("]") || tokens[i].isPunct("}")) {
                depth--
                if (depth <= 0) return i
            }
            i++
        }
        return (to - 1).coerceAtLeast(open)
    }

    private fun isOpen(token: Token) =
        token.type == TokenType.PUNCT && (token.text == "(" || token.text == "[" || token.text == "{")

    private val TYPE_KEYWORDS = setOf("class", "struct", "union", "enum")
    private val TYPE_NAME_KEYWORDS = TYPE_KEYWORDS + setOf(
        "void", "bool", "char", "char8_t", "char16_t", "char32_t", "wchar_t",
        "short", "int", "long", "float", "double", "signed", "unsigned", "auto",
        "decltype"
    )
    private val DECLARATOR_QUALIFIER_KEYWORDS = setOf(
        "const", "volatile", "signed", "unsigned", "short", "long", "typename",
        "class", "struct", "union", "enum"
    )
    private val ACCESS_KEYWORDS = setOf("public", "protected", "private")
    private val DECLARATION_PREFIXES = setOf(
        "inline", "static", "extern", "constexpr", "consteval", "constinit", "friend", "virtual",
        "explicit", "typedef", "const", "volatile", "mutable", "thread_local", "export"
    )
    private val DECLARATION_TYPE_EXPRESSION_NAMES = setOf(
        "decltype", "sizeof", "alignof", "alignas", "__attribute__", "__declspec", "noexcept"
    )
    private val NON_FUNCTION_NAME_KEYWORDS = setOf(
        "if", "for", "while", "switch", "catch", "sizeof", "alignof", "decltype", "static_assert",
        "return", "new", "delete", "requires", "__attribute__", "__declspec", "alignas"
    ) + ACCESS_KEYWORDS
    private val VARIABLE_IGNORED_NAMES = setOf(
        "static", "extern", "constexpr", "consteval", "constinit", "inline", "const", "volatile",
        "mutable", "thread_local", "register", "signed", "unsigned", "short", "long", "int", "char",
        "wchar_t", "char8_t", "char16_t", "char32_t", "bool", "float", "double", "void", "auto"
    )
    private val TEST_MACROS = setOf(
        "TEST", "TEST_F", "TEST_P", "TYPED_TEST", "TYPED_TEST_P", "FRIEND_TEST",
        "SCENARIO", "GIVEN", "WHEN", "THEN"
    )
    private val DOC_TAG_PATTERN = Regex("(?m)^[ \\t]*" + Regex.escape(DOC_TAG) + "(?![A-Za-z0-9_])")
}
