package com.qvlx.requirements

/**
 * Pure naming rules for Rust trace elements.
 *
 * Qualified names follow Rust paths where the source states them:
 * `crate_name::module::Type::method`, `<crate_name::module::Type as Trait>::method`.
 * Module paths come from the Cargo source layout and inline `mod` blocks; `#[path]`
 * attributes and macro-generated modules are not resolved.
 */
object RustTraceNaming {
    private val packageHeader = Regex("""^\s*\[\s*package\s*]\s*(#.*)?$""")
    private val anyHeader = Regex("""^\s*\[.*]\s*(#.*)?$""")
    private val nameEntry = Regex("""^\s*name\s*=\s*(?:"([^"]+)"|'([^']+)')""")

    /** Returns `[package] name` from a Cargo manifest, or null for virtual workspace manifests. */
    fun packageName(manifest: CharSequence): String? {
        var inPackage = false
        manifest.lineSequence().forEach { line ->
            when {
                packageHeader.matches(line) -> inPackage = true
                anyHeader.matches(line) -> inPackage = false
                inPackage -> nameEntry.find(line)?.let { match ->
                    return match.groupValues[1].ifEmpty { match.groupValues[2] }.trim().takeIf(String::isNotEmpty)
                }
            }
        }
        return null
    }

    fun crateIdentifier(packageName: String): String = packageName.trim().replace('-', '_')

    /**
     * Module path of a source file relative to its crate directory, for example
     * `src/flight/engine.rs` -> `flight::engine` and `src/lib.rs` -> the crate root.
     * Files outside `src/` (tests, examples, benches) keep their directory names.
     */
    fun modulePath(relativePath: String): List<String> {
        val segments = relativePath.replace('\\', '/')
            .removeSuffix(".rs")
            .split('/')
            .filter(String::isNotEmpty)
            .map { it.replace('-', '_') }
        if (segments.firstOrNull() == "src") {
            val inner = segments.drop(1)
            return when {
                inner == listOf("lib") || inner == listOf("main") -> emptyList()
                inner.lastOrNull() == "mod" -> inner.dropLast(1)
                inner.size > 2 && inner.first() == "bin" && inner.last() == "main" -> inner.dropLast(1)
                else -> inner
            }
        }
        return if (segments.size > 1 && (segments.last() == "mod" || segments.last() == "main")) {
            segments.dropLast(1)
        } else {
            segments
        }
    }

    /** Cargo integration tests and benchmarks live under `tests/` and `benches/`. */
    fun isTestPath(crateRelativePath: String): Boolean {
        val portable = crateRelativePath.replace('\\', '/')
        return portable.startsWith("tests/") || portable.startsWith("benches/")
    }

    /** Fully qualified Rust path of [item] in a file whose module path is [filePath]. */
    fun qualifiedName(filePath: List<String>, item: RustTraceParser.Item): String {
        val module = filePath + item.modulePath
        val owner = item.owner ?: return join(module + item.name)
        val ownerPath = typePath(module, owner.typeName)
        return when {
            owner.kind == RustTraceParser.OwnerKind.TRAIT -> join(module + owner.typeName + item.name)
            owner.traitName != null -> "<$ownerPath as ${owner.traitName}>::${item.name}"
            else -> "$ownerPath::${item.name}"
        }
    }

    /** The containing type or trait used for class-level aggregation, or null for free items. */
    fun parentName(filePath: List<String>, item: RustTraceParser.Item): String? {
        val owner = item.owner ?: return null
        val module = filePath + item.modulePath
        return if (owner.kind == RustTraceParser.OwnerKind.TRAIT) {
            join(module + owner.typeName)
        } else {
            typePath(module, owner.typeName)
        }
    }

    fun displayName(item: RustTraceParser.Item): String {
        val owner = item.owner
        val qualifier = when {
            owner == null -> null
            owner.traitName != null -> "<${owner.typeName.substringAfterLast("::")} as ${owner.traitName}>"
            else -> owner.typeName.substringAfterLast("::")
        }
        val name = if (item.kind == RustTraceParser.ItemKind.FUNCTION ||
            item.kind == RustTraceParser.ItemKind.METHOD
        ) {
            "${item.name}()"
        } else {
            item.name
        }
        return if (qualifier == null || item.kind.isType) name else "$qualifier::$name"
    }

    /** Resolves `crate::`, `self::`, and `super::` prefixes of an impl self type against [module]. */
    private fun typePath(module: List<String>, typeName: String): String {
        if (!typeName.first().let { it.isLetter() || it == '_' }) return join(module + typeName)
        val segments = typeName.split("::").filter(String::isNotEmpty).toMutableList()
        var base = module
        when (segments.firstOrNull()) {
            "crate" -> {
                base = module.take(1)
                segments.removeAt(0)
            }
            "self" -> segments.removeAt(0)
        }
        while (segments.firstOrNull() == "super") {
            base = if (base.size > 1) base.dropLast(1) else base
            segments.removeAt(0)
        }
        return join(base + segments)
    }

    private fun join(segments: List<String>): String = segments.filter(String::isNotEmpty).joinToString("::")
}
