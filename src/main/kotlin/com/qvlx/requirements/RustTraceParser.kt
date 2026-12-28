package com.qvlx.requirements

/**
 * IDE-independent lexical analysis of Rust source for QVLx Trace.
 *
 * Recognizes `fn`, `struct`, `enum`, `union`, `trait`, `const`, and `static`
 * items, including items declared inside function bodies, their `impl`/`trait`
 * owners, visibility, test context, `cfg` predicates, and requirement markers in
 * either supported form:
 *
 * ```text
 * #[requirements(...)]  or  #[qvlx_trace::requirements(...)]
 * /// @requirements(...)
 * ```
 *
 * The parser does not expand macros, evaluate `cfg`, or resolve names; it
 * reports what is written in the source. Every marker in the file is either
 * attached to an item or reported as a stray marker with the reason.
 */
object RustTraceParser {
    const val ATTRIBUTE_NAME = "requirements"
    const val CRATE_NAME = "qvlx_trace"
    const val DOC_TAG = "@requirements"

    val SUPPORTED_KEYS: List<String> = listOf("value", "jira_urls", "description", "classification")
    private val LIST_KEYS = setOf("value", "jira_urls")

    private const val NOT_ATTACHED =
        "Requirements marker is not attached to a traced Rust item (fn, struct, enum, union, trait, const, or static)"
    private const val IN_MACRO =
        "Requirements markers inside macros are not traced because macros are not expanded; mark an item outside the macro"
    private const val UNREAD_POSITION =
        "Requirements marker is not on a traced Rust item; place it directly on a fn, struct, enum, union, trait, const, or static"
    private const val IN_CFG_ATTR =
        "Requirements markers inside cfg_attr are not traced; use #[requirements(...)] directly on the item"

    enum class ItemKind(val elementType: String) {
        FUNCTION("Function"),
        METHOD("Method"),
        STRUCT("Struct"),
        ENUM("Enum"),
        UNION("Union"),
        TRAIT("Trait"),
        CONSTANT("Constant"),
        STATIC("Static");

        val isType: Boolean get() = this == STRUCT || this == ENUM || this == UNION || this == TRAIT
        val isValue: Boolean get() = this == CONSTANT || this == STATIC
    }

    enum class MarkerSyntax { ATTRIBUTE, DOC_COMMENT }

    data class Problem(val message: String, val startOffset: Int, val endOffset: Int)

    /** Half-open source range. */
    data class Span(val start: Int, val end: Int)

    /**
     * Source positions that let quick fixes change a marker in place.
     *
     * [values] holds the value expression of each key, [positional] the positional
     * requirement IDs, and [insertOffset] the end of the last argument, the position
     * just inside an empty `(`, or the end of the marker name when there is no
     * argument list.
     */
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
        /** Null when the marker cannot be edited safely, such as an unterminated argument list. */
        val edits: MarkerEdits? = null
    )

    enum class OwnerKind { IMPL, TRAIT }

    /**
     * Container of an associated item. For `impl` blocks [typeName] is the
     * self type without generic arguments; for traits it is the trait name.
     */
    data class Owner(
        val kind: OwnerKind,
        val typeName: String,
        val traitName: String? = null
    )

    data class Item(
        val kind: ItemKind,
        val name: String,
        val nameOffset: Int,
        val nameEndOffset: Int,
        val startOffset: Int,
        val endOffset: Int,
        val modulePath: List<String>,
        val owner: Owner?,
        val isPublic: Boolean,
        val isTest: Boolean,
        val cfg: List<String>,
        val marker: Marker?
    )

    data class StrayMarker(val marker: Marker, val reason: String)

    data class Result(
        val items: List<Item>,
        val strayMarkers: List<StrayMarker>
    ) {
        private val itemsByNameOffset: Map<Int, Item> by lazy { items.associateBy { it.nameOffset } }

        fun itemAtName(offset: Int): Item? = itemsByNameOffset[offset]
    }

    fun parse(source: CharSequence): Result {
        val parser = ItemParser(source, lex(source))
        parser.parseItems(0, parser.tokens.size, Context(emptyList(), null, ownerPublic = false, inTest = false))
        parser.reportUntracedMarkers()
        return Result(
            parser.items.sortedBy { it.nameOffset },
            parser.strayMarkers.sortedBy { it.marker.startOffset }
        )
    }

    // ---------------------------------------------------------------- lexer

    internal enum class TokenType { IDENT, LIFETIME, STRING, LITERAL, PUNCT, OUTER_DOC, INNER_DOC }

    /**
     * [text] is the identifier (without `r#`), punctuation, decoded string
     * value, or doc-comment content. [contentStart] is the source offset of
     * doc-comment content.
     */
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
        val tokens = ArrayList<Token>()
        var i = from
        while (i < to) {
            val c = source[i]
            val next = if (i + 1 < to) source[i + 1] else '\u0000'
            when {
                c.isWhitespace() -> i++
                c == '/' && next == '/' -> {
                    val end = indexOf(source, '\n', i, to)
                    val third = if (i + 2 < to) source[i + 2] else '\u0000'
                    val fourth = if (i + 3 < to) source[i + 3] else '\u0000'
                    val type = when {
                        third == '/' && fourth != '/' -> TokenType.OUTER_DOC
                        third == '!' -> TokenType.INNER_DOC
                        else -> null
                    }
                    if (type != null) {
                        tokens += Token(type, i, end, source.substring(i + 3, end), i + 3)
                    }
                    i = end
                }
                c == '/' && next == '*' -> {
                    val end = blockCommentEnd(source, i, to)
                    val third = if (i + 2 < to) source[i + 2] else '\u0000'
                    val fourth = if (i + 3 < to) source[i + 3] else '\u0000'
                    val type = when {
                        third == '*' && fourth != '*' && fourth != '/' -> TokenType.OUTER_DOC
                        third == '!' -> TokenType.INNER_DOC
                        else -> null
                    }
                    if (type != null) {
                        val terminated = end - i >= 4 && source[end - 1] == '/' && source[end - 2] == '*'
                        val contentEnd = (if (terminated) end - 2 else end).coerceAtLeast(i + 3)
                        tokens += Token(type, i, end, source.substring(i + 3, contentEnd), i + 3)
                    }
                    i = end
                }
                c == '"' -> {
                    val (end, value) = lexEscapedString(source, i + 1, to)
                    tokens += Token(TokenType.STRING, i, end, value)
                    i = end
                }
                c == '\'' -> i = lexQuote(source, i, to, tokens)
                c == 'r' && (next == '"' || next == '#') -> i = lexRawOrIdentifier(source, i, to, tokens)
                (c == 'b' || c == 'c') && (next == '"' || next == '\'' || next == 'r') -> i = lexPrefixedLiteral(source, i, to, tokens)
                isIdentifierStart(c) -> {
                    val end = identifierEnd(source, i, to)
                    tokens += Token(TokenType.IDENT, i, end, source.substring(i, end))
                    i = end
                }
                c.isDigit() -> {
                    var end = i + 1
                    while (end < to && (isIdentifierPart(source[end]) ||
                            (source[end] == '.' && end + 1 < to && source[end + 1].isDigit()))
                    ) {
                        end++
                    }
                    tokens += Token(TokenType.LITERAL, i, end, source.substring(i, end))
                    i = end
                }
                else -> {
                    val pair = if (i + 1 < to) "$c$next" else ""
                    if (pair == "::" || pair == "->" || pair == "=>") {
                        tokens += Token(TokenType.PUNCT, i, i + 2, pair)
                        i += 2
                    } else {
                        tokens += Token(TokenType.PUNCT, i, i + 1, c.toString())
                        i++
                    }
                }
            }
        }
        return tokens
    }

    private fun indexOf(source: CharSequence, target: Char, from: Int, to: Int): Int {
        var i = from
        while (i < to && source[i] != target) i++
        return i
    }

    private fun blockCommentEnd(source: CharSequence, start: Int, to: Int): Int {
        var depth = 1
        var i = start + 2
        while (i < to) {
            val c = source[i]
            val next = if (i + 1 < to) source[i + 1] else '\u0000'
            if (c == '/' && next == '*') {
                depth++
                i += 2
            } else if (c == '*' && next == '/') {
                depth--
                i += 2
                if (depth == 0) return i
            } else {
                i++
            }
        }
        return to
    }

    /** Lexes the body of a `"..."` string starting after the opening quote. */
    private fun lexEscapedString(source: CharSequence, bodyStart: Int, to: Int): Pair<Int, String> {
        val value = StringBuilder()
        var i = bodyStart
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
                    val end = (i + 2).coerceAtMost(to)
                    source.substring(i, end).toIntOrNull(16)?.let { value.append(it.toChar()) }
                    i = end
                }
                'u' -> {
                    if (i < to && source[i] == '{') {
                        val close = indexOf(source, '}', i, to)
                        source.substring(i + 1, close).replace("_", "").toIntOrNull(16)
                            ?.takeIf(Character::isValidCodePoint)
                            ?.let(value::appendCodePoint)
                        i = (close + 1).coerceAtMost(to)
                    }
                }
                '\n', '\r' -> while (i < to && source[i].isWhitespace()) i++
                else -> value.append(escape)
            }
        }
        return to to value.toString()
    }

    /** Lexes `r"..."`, `r#"..."#`, or the raw identifier `r#name` starting at [start]. */
    private fun lexRawOrIdentifier(source: CharSequence, start: Int, to: Int, tokens: MutableList<Token>): Int {
        val raw = rawStringEnd(source, start + 1, to)
        if (raw != null) {
            tokens += Token(TokenType.STRING, start, raw.first, raw.second)
            return raw.first
        }
        if (start + 2 < to && source[start + 1] == '#' && isIdentifierStart(source[start + 2])) {
            val end = identifierEnd(source, start + 2, to)
            tokens += Token(TokenType.IDENT, start, end, source.substring(start + 2, end))
            return end
        }
        val end = identifierEnd(source, start, to)
        tokens += Token(TokenType.IDENT, start, end, source.substring(start, end))
        return end
    }

    /** Lexes byte, byte-string, C-string, and their raw forms, which are never requirement values. */
    private fun lexPrefixedLiteral(source: CharSequence, start: Int, to: Int, tokens: MutableList<Token>): Int {
        val next = source[start + 1]
        val end = when {
            next == '"' -> lexEscapedString(source, start + 2, to).first
            next == '\'' && source[start] == 'b' -> quotedCharEnd(source, start + 1, to)
            next == 'r' -> rawStringEnd(source, start + 2, to)?.first
            else -> null
        }
        if (end == null) {
            val identifier = identifierEnd(source, start, to)
            tokens += Token(TokenType.IDENT, start, identifier, source.substring(start, identifier))
            return identifier
        }
        tokens += Token(TokenType.LITERAL, start, end, source.substring(start, end))
        return end
    }

    /** Returns the end offset and content of a raw string whose `#`/`"` sequence begins at [hashStart]. */
    private fun rawStringEnd(source: CharSequence, hashStart: Int, to: Int): Pair<Int, String>? {
        var hashes = 0
        while (hashStart + hashes < to && source[hashStart + hashes] == '#') hashes++
        val quote = hashStart + hashes
        if (quote >= to || source[quote] != '"') return null
        var i = quote + 1
        while (i < to) {
            if (source[i] == '"') {
                var closing = 0
                while (closing < hashes && i + 1 + closing < to && source[i + 1 + closing] == '#') closing++
                if (closing == hashes) {
                    return (i + 1 + hashes) to source.substring(quote + 1, i)
                }
            }
            i++
        }
        return to to source.substring(quote + 1, to)
    }

    /** Distinguishes character literals from lifetimes and labels. */
    private fun lexQuote(source: CharSequence, start: Int, to: Int, tokens: MutableList<Token>): Int {
        val end = quotedCharEnd(source, start, to)
        if (end > start + 1) {
            tokens += Token(TokenType.LITERAL, start, end, source.substring(start, end))
            return end
        }
        var lifetimeEnd = start + 1
        while (lifetimeEnd < to && isIdentifierPart(source[lifetimeEnd])) lifetimeEnd++
        tokens += if (lifetimeEnd > start + 1) {
            Token(TokenType.LIFETIME, start, lifetimeEnd, source.substring(start, lifetimeEnd))
        } else {
            Token(TokenType.PUNCT, start, start + 1, "'")
        }
        return lifetimeEnd.coerceAtLeast(start + 1)
    }

    /** Returns the end of a character literal at [quote], or `quote + 1` when it is not one. */
    private fun quotedCharEnd(source: CharSequence, quote: Int, to: Int): Int {
        if (quote + 1 < to && source[quote + 1] == '\\') {
            val close = indexOf(source, '\'', quote + 3, to)
            return if (close < to) close + 1 else quote + 1
        }
        if (quote + 2 < to && source[quote + 2] == '\'' && source[quote + 1] != '\'') return quote + 3
        if (quote + 3 < to && Character.isHighSurrogate(source[quote + 1]) && source[quote + 3] == '\'') {
            return quote + 4
        }
        return quote + 1
    }

    private fun identifierEnd(source: CharSequence, start: Int, to: Int): Int {
        var end = start + 1
        while (end < to && isIdentifierPart(source[end])) end++
        return end
    }

    private fun isIdentifierStart(c: Char): Boolean = c == '_' || Character.isUnicodeIdentifierStart(c)

    private fun isIdentifierPart(c: Char): Boolean =
        c == '_' || (Character.isUnicodeIdentifierPart(c) && !Character.isIdentifierIgnorable(c))

    // --------------------------------------------------------------- items

    /**
     * [local] is set inside function bodies, whose items are reachable only from
     * the enclosing block and are therefore private.
     */
    private class Context(
        val modulePath: List<String>,
        val owner: Owner?,
        val ownerPublic: Boolean,
        val inTest: Boolean,
        val local: Boolean = false
    )

    private class Attribute(
        val start: Int,
        val end: Int,
        val closeIndex: Int,
        val path: List<String>,
        val pathEnd: Int,
        val argsOpen: Int,
        val argsClose: Int,
        val hasEquals: Boolean
    ) {
        val isRequirements: Boolean
            get() = path == listOf(ATTRIBUTE_NAME) || path == listOf(CRATE_NAME, ATTRIBUTE_NAME)
        val isCfg: Boolean get() = path == listOf("cfg")
        val isTestHarness: Boolean get() = path.lastOrNull() == "test" || path.lastOrNull() == "bench"
    }

    private class ItemParser(val source: CharSequence, val tokens: List<Token>) {
        val items = mutableListOf<Item>()
        val strayMarkers = mutableListOf<StrayMarker>()
        private val macroRanges = mutableListOf<IntRange>()

        /** Outer attributes and doc comments read before an item or statement. */
        private inner class Outer(
            val next: Int,
            val attributes: List<Attribute>,
            val docs: List<Token>,
            val start: Int,
            val inTest: Boolean
        ) {
            val markers: List<Marker>
                get() = (attributes.mapNotNull(::attributeMarker) + docMarkers(docs)).sortedBy { it.startOffset }
        }

        /** Reads attributes and doc comments from [from]; inner ones are reported or applied to [inTest]. */
        private fun readOuter(from: Int, to: Int, inTest: Boolean): Outer {
            var scopeInTest = inTest
            val attributes = mutableListOf<Attribute>()
            val docs = mutableListOf<Token>()
            var outerStart = -1
            var i = from
            while (i < to) {
                val token = tokens[i]
                if (token.type == TokenType.OUTER_DOC) {
                    if (outerStart < 0) outerStart = token.start
                    docs += token
                    i++
                } else if (token.type == TokenType.INNER_DOC) {
                    docMarkers(listOf(token)).forEach {
                        stray(it, "Inner doc comments (//!) are not traced; use /// on the item")
                    }
                    i++
                } else if (token.isPunct("#") && i + 1 < to && tokens[i + 1].isPunct("[")) {
                    val attribute = readAttribute(i, i + 1, to)
                    if (outerStart < 0) outerStart = attribute.start
                    attributes += attribute
                    i = attribute.closeIndex + 1
                } else if (token.isPunct("#") && i + 2 < to &&
                    tokens[i + 1].isPunct("!") && tokens[i + 2].isPunct("[")
                ) {
                    val attribute = readAttribute(i, i + 2, to)
                    if (isCfgTest(attribute)) scopeInTest = true
                    attributeMarker(attribute)?.let {
                        stray(it, "Inner attributes are not traced; place #[requirements(...)] on an item")
                    }
                    i = attribute.closeIndex + 1
                } else {
                    break
                }
            }
            return Outer(i, attributes, docs, outerStart, scopeInTest)
        }

        fun parseItems(from: Int, to: Int, context: Context) {
            var inTest = context.inTest
            var i = from
            while (i < to) {
                val outer = readOuter(i, to, inTest)
                inTest = outer.inTest
                i = outer.next
                val markers = outer.markers
                if (i >= to) {
                    markers.forEach { stray(it, NOT_ATTACHED) }
                    break
                }
                i = parseItem(i, to, context, inTest, outer.attributes, markers, outer.start)
            }
        }

        /**
         * Finds items declared inside a function body. Items are recognized only where
         * a statement can begin, so `*const T`, `const { .. }` blocks, and `fn` pointer
         * types are not mistaken for items; macro arguments are not read.
         */
        private fun parseBody(from: Int, to: Int, context: Context, statements: Boolean) {
            var k = from
            var statementStart = statements
            while (k < to) {
                if (statementStart) {
                    val outer = readOuter(k, to, context.inTest)
                    if (outer.next < to && startsItem(outer.next, to)) {
                        k = parseItem(outer.next, to, context, outer.inTest, outer.attributes, outer.markers, outer.start)
                        continue
                    }
                    outer.markers.forEach { stray(it, NOT_ATTACHED) }
                    if (outer.next > k) {
                        k = outer.next
                        continue
                    }
                }
                val token = tokens[k]
                when {
                    isMacroCall(k, to) -> {
                        val end = skipMacroInvocation(k, to)
                        macroRanges += token.start until tokens[end].end
                        statementStart = tokens[end].isPunct(";") || tokens[end].isPunct("}")
                        k = end + 1
                    }
                    token.isPunct("{") -> {
                        val close = matching(k, to)
                        parseBody(k + 1, close, context, statements = true)
                        statementStart = true
                        k = close + 1
                    }
                    token.isPunct("(") || token.isPunct("[") -> {
                        val close = matching(k, to)
                        parseBody(k + 1, close, context, statements = false)
                        statementStart = false
                        k = close + 1
                    }
                    else -> {
                        statementStart = token.isPunct(";")
                        k++
                    }
                }
            }
        }

        /** True when the tokens at [start] declare an item rather than begin an expression or `let`. */
        private fun startsItem(start: Int, to: Int): Boolean {
            var i = start
            if (tokens[i].isIdent("pub")) {
                i++
                if (i < to && tokens[i].isPunct("(")) i = matching(i, to) + 1
            }
            while (i < to) {
                val token = tokens[i]
                val next = if (i + 1 < to) tokens[i + 1] else null
                if (token.isIdent("const") && next?.type == TokenType.IDENT && next.text in FN_QUALIFIERS) {
                    i++
                } else if (token.type == TokenType.IDENT && token.text in ITEM_QUALIFIERS && next?.type == TokenType.IDENT) {
                    i++
                } else if (token.isIdent("extern")) {
                    if (next?.isIdent("crate") == true) return true
                    var j = i + 1
                    if (j < to && tokens[j].type == TokenType.STRING) j++
                    if (j < to && tokens[j].isPunct("{")) return true
                    i = j
                } else {
                    break
                }
            }
            if (i >= to) return false
            val keyword = tokens[i]
            // A raw identifier such as r#impl is an ordinary name.
            if (keyword.type != TokenType.IDENT || keyword.end - keyword.start != keyword.text.length) return false
            val next = if (i + 1 < to) tokens[i + 1] else null
            return when (keyword.text) {
                "fn", "struct", "enum", "union", "trait", "mod", "type", "const" -> next?.type == TokenType.IDENT
                "static" -> next?.type == TokenType.IDENT && next.text != "move"
                "impl", "use" -> true
                else -> false
            }
        }

        /** Context for items declared in the body of [function], named below its path like rustc does. */
        private fun bodyContext(context: Context, function: String, inTest: Boolean): Context {
            val owner = context.owner
            val scope = when {
                owner == null -> listOf(function)
                owner.traitName != null ->
                    listOf("<${owner.typeName.substringAfterLast("::")} as ${owner.traitName}>", function)
                else -> listOf(owner.typeName.substringAfterLast("::"), function)
            }
            return Context(context.modulePath + scope, null, ownerPublic = false, inTest = inTest, local = true)
        }

        private fun isMacroCall(start: Int, to: Int): Boolean {
            if (tokens[start].type != TokenType.IDENT && !tokens[start].isPunct("::")) return false
            if (!isMacroInvocation(start, to)) return false
            var k = start
            while (k < to && !tokens[k].isPunct("!")) k++
            k++
            if (k < to && tokens[k].type == TokenType.IDENT) k++
            return k < to && isOpen(tokens[k])
        }

        /**
         * Reports every requirements marker that is neither attached to a traced item
         * nor already reported, so no marker in the file is silently ignored.
         */
        fun reportUntracedMarkers() {
            val accounted = HashSet<Int>()
            items.forEach { item -> item.marker?.let { accounted += it.startOffset } }
            strayMarkers.forEach { accounted += it.marker.startOffset }
            var k = 0
            while (k < tokens.size) {
                val token = tokens[k]
                val found = when {
                    token.type == TokenType.OUTER_DOC || token.type == TokenType.INNER_DOC -> {
                        var end = k
                        while (end + 1 < tokens.size && tokens[end + 1].type == token.type) end++
                        val run = tokens.subList(k, end + 1)
                        k = end
                        docMarkers(run).map { it to null }
                    }
                    token.isPunct("#") && k + 1 < tokens.size && tokens[k + 1].isPunct("[") ->
                        untracedAttribute(readAttribute(k, k + 1, tokens.size))
                    token.isPunct("#") && k + 2 < tokens.size && tokens[k + 1].isPunct("!") && tokens[k + 2].isPunct("[") ->
                        untracedAttribute(readAttribute(k, k + 2, tokens.size))
                    else -> emptyList()
                }
                found.filter { (marker, _) -> accounted.add(marker.startOffset) }.forEach { (marker, reason) ->
                    stray(
                        marker,
                        reason ?: if (macroRanges.any { marker.startOffset in it }) IN_MACRO else UNREAD_POSITION
                    )
                }
                k++
            }
        }

        /** A requirements attribute, or a `cfg_attr` that wraps one, with its reason when known. */
        private fun untracedAttribute(attribute: Attribute): List<Pair<Marker, String?>> {
            attributeMarker(attribute)?.let { return listOf(it to null) }
            if (attribute.path != listOf("cfg_attr") || attribute.argsOpen < 0) return emptyList()
            var k = attribute.argsOpen + 1
            while (k < attribute.argsClose) {
                if (tokens[k].isPunct(",")) {
                    var j = k + 1
                    if (j < attribute.argsClose && tokens[j].isIdent(CRATE_NAME) &&
                        j + 1 < attribute.argsClose && tokens[j + 1].isPunct("::")
                    ) {
                        j += 2
                    }
                    if (j < attribute.argsClose && tokens[j].isIdent(ATTRIBUTE_NAME)) {
                        return listOf(emptyMarker(MarkerSyntax.ATTRIBUTE, attribute.start, attribute.end, null) to IN_CFG_ATTR)
                    }
                } else if (isOpen(tokens[k])) {
                    k = matching(k, attribute.argsClose)
                }
                k++
            }
            return emptyList()
        }

        private fun parseItem(
            start: Int,
            to: Int,
            context: Context,
            inTest: Boolean,
            attributes: List<Attribute>,
            markers: List<Marker>,
            outerStart: Int
        ): Int {
            var i = start
            var isPub = false
            if (tokens[i].isIdent("pub")) {
                isPub = true
                i++
                if (i < to && tokens[i].isPunct("(")) {
                    val close = matching(i, to)
                    if (close == i + 2 && tokens[i + 1].isIdent("self")) isPub = false
                    i = close + 1
                }
            }
            while (i < to) {
                val token = tokens[i]
                val next = if (i + 1 < to) tokens[i + 1] else null
                if (token.isIdent("const") && next?.type == TokenType.IDENT && next.text in FN_QUALIFIERS) {
                    i++
                } else if (token.type == TokenType.IDENT && token.text in ITEM_QUALIFIERS &&
                    next?.type == TokenType.IDENT
                ) {
                    i++
                } else if (token.isIdent("extern")) {
                    if (next?.isIdent("crate") == true) {
                        return skipped(skipToSemicolon(i, to), markers, NOT_ATTACHED)
                    }
                    var j = i + 1
                    if (j < to && tokens[j].type == TokenType.STRING) j++
                    if (j < to && tokens[j].isPunct("{")) {
                        return skipped(matching(j, to), markers, "Foreign items in extern blocks are not traced")
                    }
                    i = j
                } else {
                    break
                }
            }
            if (i >= to) {
                markers.forEach { stray(it, NOT_ATTACHED) }
                return to
            }

            val keyword = tokens[i]
            val isTest = inTest || attributes.any { it.isTestHarness || isCfgTest(it) }
            val cfg = attributes.filter { it.isCfg && it.argsOpen >= 0 }.map(::argumentText)
            val itemStart = if (outerStart >= 0) outerStart else tokens[start].start

            fun nameAt(index: Int): Token? =
                tokens.getOrNull(index)?.takeIf { index < to && it.type == TokenType.IDENT }

            fun add(kind: ItemKind, name: Token, endIndex: Int, owner: Owner? = context.owner) {
                markers.drop(1).forEach {
                    stray(it, "Only one requirements marker is allowed per item; combine the values into the first marker")
                }
                items += Item(
                    kind = kind,
                    name = name.text,
                    nameOffset = name.start,
                    nameEndOffset = name.end,
                    startOffset = itemStart,
                    endOffset = maxOf(tokens[endIndex].end, name.end),
                    modulePath = context.modulePath,
                    owner = owner,
                    isPublic = !context.local && (isPub || (context.owner != null && context.ownerPublic)),
                    isTest = isTest,
                    cfg = cfg,
                    marker = markers.firstOrNull()
                )
            }

            when {
                keyword.isIdent("fn") -> {
                    val name = nameAt(i + 1) ?: return skipped(i, markers, NOT_ATTACHED)
                    val body = findBody(i + 2, to)
                    val hasBody = body >= 0 && tokens[body].isPunct("{")
                    val end = if (hasBody) matching(body, to) else body
                    add(if (context.owner != null) ItemKind.METHOD else ItemKind.FUNCTION, name, end)
                    if (hasBody) parseBody(body + 1, end, bodyContext(context, name.text, isTest), statements = true)
                    return end + 1
                }
                keyword.isIdent("struct") || keyword.isIdent("enum") ||
                    (keyword.isIdent("union") && nameAt(i + 1) != null) -> {
                    val name = nameAt(i + 1) ?: return skipped(i, markers, NOT_ATTACHED)
                    val kind = when (keyword.text) {
                        "struct" -> ItemKind.STRUCT
                        "enum" -> ItemKind.ENUM
                        else -> ItemKind.UNION
                    }
                    val end = itemEnd(i + 2, to)
                    add(kind, name, end, owner = null)
                    return end + 1
                }
                keyword.isIdent("trait") -> {
                    val name = nameAt(i + 1) ?: return skipped(i, markers, NOT_ATTACHED)
                    val body = findBody(i + 2, to)
                    if (!tokens[body].isPunct("{")) {
                        add(ItemKind.TRAIT, name, body, owner = null)
                        return body + 1
                    }
                    val close = matching(body, to)
                    add(ItemKind.TRAIT, name, close, owner = null)
                    parseItems(
                        body + 1,
                        close,
                        Context(
                            context.modulePath,
                            Owner(OwnerKind.TRAIT, name.text),
                            ownerPublic = isPub,
                            inTest = isTest,
                            local = context.local
                        )
                    )
                    return close + 1
                }
                keyword.isIdent("impl") -> {
                    markers.forEach { stray(it, "impl blocks are not traced; mark the individual items in the block") }
                    val body = findBody(i + 1, to)
                    if (!tokens[body].isPunct("{")) return body + 1
                    val close = matching(body, to)
                    val owner = implOwner(i + 1, body)
                    parseItems(
                        body + 1,
                        close,
                        Context(context.modulePath, owner, ownerPublic = owner.traitName != null, inTest = isTest, local = context.local)
                    )
                    return close + 1
                }
                keyword.isIdent("mod") -> {
                    markers.forEach { stray(it, "Modules are not traced; mark the items inside the module") }
                    val name = nameAt(i + 1) ?: return i + 1
                    if (i + 2 < to && tokens[i + 2].isPunct("{")) {
                        val close = matching(i + 2, to)
                        parseItems(
                            i + 3,
                            close,
                            Context(context.modulePath + name.text, null, ownerPublic = false, inTest = isTest, local = context.local)
                        )
                        return close + 1
                    }
                    return skipToSemicolon(i, to) + 1
                }
                keyword.isIdent("const") || keyword.isIdent("static") -> {
                    var nameIndex = i + 1
                    if (keyword.isIdent("static") && nameIndex < to && tokens[nameIndex].isIdent("mut")) nameIndex++
                    val end = skipToSemicolon(nameIndex, to)
                    val name = nameAt(nameIndex)
                    if (name == null || name.text == "_") return skipped(end, markers, NOT_ATTACHED)
                    add(if (keyword.isIdent("const")) ItemKind.CONSTANT else ItemKind.STATIC, name, end)
                    return end + 1
                }
                else -> {
                    val end = when {
                        keyword.isIdent("use") || keyword.isIdent("type") -> skipToSemicolon(i, to)
                        isMacroInvocation(i, to) -> skipMacroInvocation(i, to).also { macroRanges += keyword.start until tokens[it].end }
                        keyword.isPunct("{") -> matching(i, to)
                        else -> i
                    }
                    return skipped(end, markers, NOT_ATTACHED)
                }
            }
        }

        private fun skipped(endIndex: Int, markers: List<Marker>, reason: String): Int {
            markers.forEach { stray(it, reason) }
            return endIndex + 1
        }

        private fun stray(marker: Marker, reason: String) {
            strayMarkers += StrayMarker(marker, reason)
        }

        private fun readAttribute(hashIndex: Int, openIndex: Int, to: Int): Attribute {
            val close = matching(openIndex, to)
            var j = openIndex + 1
            if (j < close && tokens[j].isPunct("::")) j++
            val path = mutableListOf<String>()
            var pathEnd = tokens[openIndex].end
            while (j < close && tokens[j].type == TokenType.IDENT) {
                path += tokens[j].text
                pathEnd = tokens[j].end
                j++
                if (j < close && tokens[j].isPunct("::")) j++ else break
            }
            val argsOpen = if (j < close && tokens[j].isPunct("(")) j else -1
            return Attribute(
                start = tokens[hashIndex].start,
                end = tokens[close].end,
                closeIndex = close,
                path = path,
                pathEnd = pathEnd,
                argsOpen = argsOpen,
                argsClose = if (argsOpen >= 0) matching(argsOpen, close + 1) else -1,
                hasEquals = j < close && tokens[j].isPunct("=")
            )
        }

        private fun argumentText(attribute: Attribute): String {
            if (attribute.argsClose <= attribute.argsOpen + 1) return ""
            return collapseWhitespace(
                source.subSequence(tokens[attribute.argsOpen + 1].start, tokens[attribute.argsClose - 1].end)
            )
        }

        private fun isCfgTest(attribute: Attribute): Boolean =
            attribute.isCfg && attribute.argsOpen >= 0 &&
                cfgRequiresTest(attribute.argsOpen + 1, attribute.argsClose)

        /** True when a cfg predicate can only hold under `cfg(test)`: `test` or `all(.., test, ..)`. */
        private fun cfgRequiresTest(from: Int, to: Int): Boolean {
            if (to - from == 1) return tokens[from].isIdent("test")
            if (to - from < 3 || !tokens[from].isIdent("all") || !tokens[from + 1].isPunct("(")) return false
            val close = matching(from + 1, to)
            var partStart = from + 2
            var k = partStart
            while (k <= close) {
                if (k == close || tokens[k].isPunct(",")) {
                    if (k > partStart && cfgRequiresTest(partStart, k)) return true
                    partStart = k + 1
                } else if (isOpen(tokens[k])) {
                    k = matching(k, close)
                }
                k++
            }
            return false
        }

        private fun attributeMarker(attribute: Attribute): Marker? {
            if (!attribute.isRequirements) return null
            if (attribute.hasEquals) {
                return emptyMarker(
                    MarkerSyntax.ATTRIBUTE,
                    attribute.start,
                    attribute.end,
                    "Use #[requirements(...)]; the key-value attribute form is not supported"
                )
            }
            if (attribute.argsOpen < 0) {
                return emptyMarker(MarkerSyntax.ATTRIBUTE, attribute.start, attribute.end, null)
                    .copy(edits = MarkerEdits(emptyMap(), null, null, attribute.pathEnd, hasArgumentList = false))
            }
            val closed = tokens[attribute.argsClose].isPunct(")")
            val arguments = tokens.subList(attribute.argsOpen + 1, if (closed) attribute.argsClose else attribute.closeIndex)
            return parseMarkerArguments(
                MarkerSyntax.ATTRIBUTE,
                attribute.start,
                attribute.end,
                arguments,
                { it },
                if (closed) emptyList() else listOf(Problem("Unterminated requirements argument list", attribute.start, attribute.end)),
                argumentsStart = if (closed) tokens[attribute.argsOpen].end else null
            )
        }

        /** Finds `@requirements(...)` markers at the start of a doc-comment line. */
        private fun docMarkers(docs: List<Token>): List<Marker> {
            if (docs.isEmpty()) return emptyList()
            val text = StringBuilder()
            val offsets = ArrayList<Int>()
            docs.forEach { doc ->
                val content = doc.text.toCharArray()
                if (source[doc.start + 1] == '*') {
                    var lineStart = true
                    for (k in content.indices) {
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
                content.forEachIndexed { k, character ->
                    text.append(character)
                    offsets += doc.contentStart + k
                }
                text.append('\n')
                offsets += doc.end
            }
            return DOC_TAG_PATTERN.findAll(text).map { match ->
                val tagStart = match.range.last + 1 - DOC_TAG.length
                var position = match.range.last + 1
                while (position < text.length && (text[position] == ' ' || text[position] == '\t')) position++
                val markerStart = offsets[tagStart]
                if (position >= text.length || text[position] != '(') {
                    val nameEnd = offsets[match.range.last] + 1
                    return@map emptyMarker(MarkerSyntax.DOC_COMMENT, markerStart, nameEnd, null)
                        .copy(edits = MarkerEdits(emptyMap(), null, null, nameEnd, hasArgumentList = false))
                }
                val argumentTokens = lex(text, position, text.length)
                    .filter { it.type != TokenType.OUTER_DOC && it.type != TokenType.INNER_DOC }
                val close = matchingIn(argumentTokens, 0)
                val closed = argumentTokens[close].isPunct(")")
                val endIndex = if (closed) argumentTokens[close].end else text.length
                val markerEnd = offsets[(endIndex - 1).coerceAtLeast(tagStart)] + 1
                parseMarkerArguments(
                    MarkerSyntax.DOC_COMMENT,
                    markerStart,
                    markerEnd,
                    argumentTokens.subList(1, if (closed) close else argumentTokens.size),
                    { offsets[it.coerceIn(0, offsets.size - 1)] },
                    if (closed) emptyList() else listOf(
                        Problem("Unterminated @requirements(...) argument list", markerStart, markerEnd)
                    ),
                    argumentsStart = if (closed) offsets[argumentTokens[0].start] + 1 else null
                )
            }.toList()
        }

        private fun implOwner(from: Int, bodyOpen: Int): Owner {
            var k = from
            if (k < bodyOpen && tokens[k].isPunct("<")) k = closingAngle(k, bodyOpen) + 1
            if (k < bodyOpen && tokens[k].isIdent("const")) k++
            var headerEnd = bodyOpen
            var forIndex = -1
            var angle = 0
            var j = k
            while (j < bodyOpen) {
                val token = tokens[j]
                when {
                    token.isPunct("<") -> angle++
                    token.isPunct(">") -> if (angle > 0) angle--
                    isOpen(token) -> j = matching(j, bodyOpen)
                    angle == 0 && token.isIdent("where") -> {
                        headerEnd = j
                        break
                    }
                    angle == 0 && forIndex < 0 && token.isIdent("for") &&
                        !(j + 1 < bodyOpen && tokens[j + 1].isPunct("<")) -> forIndex = j
                }
                j++
            }
            return if (forIndex > k) {
                Owner(
                    OwnerKind.IMPL,
                    simplifyTypeName(text(forIndex + 1, headerEnd)),
                    text(k, forIndex).ifBlank { null }
                )
            } else {
                Owner(OwnerKind.IMPL, simplifyTypeName(text(k, headerEnd)))
            }
        }

        private fun text(from: Int, to: Int): String =
            if (to <= from) "" else collapseWhitespace(source.subSequence(tokens[from].start, tokens[to - 1].end))

        private fun closingAngle(open: Int, to: Int): Int {
            var depth = 0
            var k = open
            while (k < to) {
                val token = tokens[k]
                if (token.isPunct("<")) depth++
                if (token.isPunct(">")) {
                    depth--
                    if (depth == 0) return k
                }
                if (isOpen(token)) k = matching(k, to)
                k++
            }
            return to - 1
        }

        /** Index of the body `{` or terminating `;` of an item header, ignoring nested generics. */
        private fun findBody(from: Int, to: Int): Int {
            var angle = 0
            var k = from
            while (k < to) {
                val token = tokens[k]
                if (token.type == TokenType.PUNCT) {
                    when (token.text) {
                        "<" -> angle++
                        ">" -> if (angle > 0) angle--
                        "(", "[" -> k = matching(k, to)
                        "{" -> if (angle == 0) return k else k = matching(k, to)
                        ";" -> if (angle == 0) return k
                    }
                }
                k++
            }
            return (to - 1).coerceAtLeast(from - 1)
        }

        private fun itemEnd(from: Int, to: Int): Int {
            val body = findBody(from, to)
            return if (body >= 0 && tokens[body].isPunct("{")) matching(body, to) else body
        }

        private fun skipToSemicolon(from: Int, to: Int): Int {
            var k = from
            while (k < to) {
                val token = tokens[k]
                if (isOpen(token)) {
                    k = matching(k, to)
                } else if (token.isPunct(";")) {
                    return k
                }
                k++
            }
            return to - 1
        }

        private fun isMacroInvocation(start: Int, to: Int): Boolean {
            var k = start
            if (k < to && tokens[k].isPunct("::")) k++
            var segments = 0
            while (k < to && tokens[k].type == TokenType.IDENT) {
                segments++
                k++
                if (k < to && tokens[k].isPunct("::")) k++ else break
            }
            return segments > 0 && k < to && tokens[k].isPunct("!")
        }

        private fun skipMacroInvocation(start: Int, to: Int): Int {
            var k = start
            while (k < to && !tokens[k].isPunct("!")) k++
            k++
            if (k < to && tokens[k].type == TokenType.IDENT) k++
            if (k >= to || !isOpen(tokens[k])) return (k - 1).coerceAtMost(to - 1)
            val close = matching(k, to)
            return if (close + 1 < to && tokens[close + 1].isPunct(";")) close + 1 else close
        }

        private fun matching(open: Int, to: Int): Int = matchingIn(tokens, open, to)
    }

    // -------------------------------------------------------- marker values

    private fun emptyMarker(syntax: MarkerSyntax, start: Int, end: Int, problem: String?): Marker =
        Marker(
            syntax,
            start,
            end,
            emptyList(),
            emptyList(),
            "",
            "",
            listOfNotNull(problem?.let { Problem(it, start, end) })
        )

    private fun parseMarkerArguments(
        syntax: MarkerSyntax,
        markerStart: Int,
        markerEnd: Int,
        arguments: List<Token>,
        offset: (Int) -> Int,
        initialProblems: List<Problem>,
        argumentsStart: Int?
    ): Marker {
        val problems = initialProblems.toMutableList()
        val values = linkedMapOf<String, List<String>>()
        val valueSpans = linkedMapOf<String, Span>()
        val positional = mutableListOf<String>()
        var positionalSpan: Span? = null
        var lastArgument: Token? = null
        var keyed = false

        fun span(first: Token, last: Token) = Span(offset(first.start), offset(last.end - 1) + 1)

        fun problem(message: String, token: Token) {
            problems += Problem(message, offset(token.start), offset(token.end - 1) + 1)
        }

        fun nextArgument(from: Int): Int {
            var k = from
            while (k < arguments.size && !arguments[k].isPunct(",")) {
                if (isOpen(arguments[k])) k = matchingIn(arguments, k)
                k++
            }
            return k
        }

        var i = 0
        while (i < arguments.size) {
            val token = arguments[i]
            lastArgument = token
            if (token.type == TokenType.STRING) {
                if (keyed) {
                    problem("Positional requirement IDs must come before key = value arguments", token)
                } else {
                    positional += token.text
                    positionalSpan = Span(positionalSpan?.start ?: span(token, token).start, span(token, token).end)
                }
                i++
            } else if (token.type == TokenType.IDENT) {
                val key = token.text
                val equals = arguments.getOrNull(i + 1)
                val value = arguments.getOrNull(i + 2)
                when {
                    key !in SUPPORTED_KEYS -> {
                        problem(unknownKeyMessage(key), token)
                        i = nextArgument(i)
                    }
                    equals == null || !equals.isPunct("=") || value == null -> {
                        problem("Expected '$key = \"...\"'", token)
                        i = nextArgument(i)
                    }
                    else -> {
                        val duplicate = key in values || (key == "value" && positional.isNotEmpty())
                        if (duplicate) problem("Duplicate requirements key '$key'", token)
                        keyed = true
                        val valueEnd = if (value.isPunct("[")) {
                            matchingIn(arguments, i + 2)
                        } else {
                            (nextArgument(i + 2) - 1).coerceAtLeast(i + 2)
                        }
                        valueSpans.putIfAbsent(key, span(value, arguments[valueEnd]))
                        val parsed = when {
                            value.type == TokenType.STRING -> listOf(value.text)
                            value.isPunct("[") && key in LIST_KEYS -> {
                                val close = matchingIn(arguments, i + 2)
                                val elements = mutableListOf<String>()
                                var k = i + 3
                                while (k < close) {
                                    val element = arguments[k]
                                    if (element.type == TokenType.STRING) {
                                        elements += element.text
                                    } else if (!element.isPunct(",")) {
                                        problem("'$key' entries must be string literals", element)
                                    }
                                    k++
                                }
                                i = close - 2
                                elements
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
                }
            } else {
                problem("Expected a requirement ID string or a key = value argument", token)
                i = nextArgument(i)
            }
            if (i < arguments.size) {
                if (arguments[i].isPunct(",")) {
                    i++
                } else {
                    problem("Expected ',' between requirements arguments", arguments[i])
                    i = nextArgument(i) + 1
                }
            }
        }

        fun list(key: String): List<String> = values[key].orEmpty().map(String::trim).filter(String::isNotEmpty)

        val lastToken = arguments.lastOrNull { !it.isPunct(",") }
        return Marker(
            syntax = syntax,
            startOffset = markerStart,
            endOffset = markerEnd,
            requirementIds = (positional.map(String::trim).filter(String::isNotEmpty) + list("value")).distinct(),
            jiraUrls = list("jira_urls").distinct(),
            description = values["description"]?.firstOrNull()?.trim().orEmpty(),
            classification = values["classification"]?.firstOrNull()?.trim().orEmpty(),
            problems = problems,
            edits = argumentsStart?.let { start ->
                MarkerEdits(
                    values = valueSpans,
                    positional = positionalSpan,
                    lastArgumentStart = lastArgument?.let { offset(it.start) },
                    insertOffset = lastToken?.let { offset(it.end - 1) + 1 } ?: start,
                    hasArgumentList = true
                )
            }
        )
    }

    private fun unknownKeyMessage(key: String): String = when (key) {
        "jiraUrls" -> "Unknown requirements key 'jiraUrls'; use 'jira_urls' in Rust"
        "level" -> "'level' is not supported in Rust markers; use 'classification'"
        else -> "Unknown requirements key '$key'; expected ${SUPPORTED_KEYS.joinToString(", ")}"
    }

    // -------------------------------------------------------------- helpers

    private val FN_QUALIFIERS = setOf("fn", "unsafe", "async", "extern")
    private val ITEM_QUALIFIERS = setOf("async", "unsafe", "safe", "default", "auto")
    private val DOC_TAG_PATTERN = Regex("(?m)^[ \\t]*" + Regex.escape(DOC_TAG) + "(?![A-Za-z0-9_])")

    private fun isOpen(token: Token): Boolean =
        token.type == TokenType.PUNCT && (token.text == "(" || token.text == "[" || token.text == "{")

    /** Index of the bracket closing [open] within [tokens], or the last index before [to] when unbalanced. */
    private fun matchingIn(tokens: List<Token>, open: Int, to: Int = tokens.size): Int {
        var depth = 0
        var k = open
        while (k < to) {
            val token = tokens[k]
            if (token.type == TokenType.PUNCT) {
                when (token.text) {
                    "(", "[", "{" -> depth++
                    ")", "]", "}" -> {
                        depth--
                        if (depth <= 0) return k
                    }
                }
            }
            k++
        }
        return (to - 1).coerceAtLeast(open)
    }

    private fun collapseWhitespace(value: CharSequence): String =
        value.toString().trim().replace(Regex("\\s+"), " ")

    /** `&'a mut Engine<T>` becomes `Engine`; paths and non-generic types are kept as written. */
    internal fun simplifyTypeName(type: String): String {
        val withoutGenerics = StringBuilder()
        var depth = 0
        type.forEach { character ->
            when {
                character == '<' -> depth++
                character == '>' && depth > 0 -> depth--
                depth == 0 -> withoutGenerics.append(character)
            }
        }
        return collapseWhitespace(withoutGenerics)
            .replace(Regex("^&\\s*('[A-Za-z_][A-Za-z0-9_]*\\s*)?(mut\\s+)?"), "")
            .replace(Regex("^dyn\\s+"), "")
            .replace(" ::", "::")
            .replace(":: ", "::")
            .trim()
            .ifEmpty { "_" }
    }
}
