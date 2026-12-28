package com.qvlx.requirements

import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.net.URI

sealed interface ArtifactStableId {
    data class RustMarker(
        val relativePath: String,
        val line: Int,
        val role: String
    ) : ArtifactStableId

    data class Unsupported(val message: String) : ArtifactStableId
    data class Malformed(val message: String) : ArtifactStableId
}

object CiEvidenceNavigation {
    fun parseStableId(value: String): ArtifactStableId {
        if (!value.startsWith(RUST_MARKER_PREFIX)) {
            val kind = value.substringBefore(':', value).takeIf { it.isNotBlank() }
            return if (kind in JAVA_STYLE_KINDS) {
                ArtifactStableId.Unsupported(
                    "Java-style stable ID '$kind' is not supported for external report navigation; " +
                        "PSI symbols are not resolved."
                )
            } else if (kind in RUST_SYMBOL_KINDS) {
                ArtifactStableId.Unsupported(
                    "Rust symbol stable ID '$kind' is not supported for external report navigation; " +
                        "symbols are not resolved. Open the item from the Trace Workspace instead."
                )
            } else {
                ArtifactStableId.Unsupported(
                    "Stable ID format is unsupported; expected " +
                        "'RustMarker:<repository-relative-path>:<one-based-line>:<role>'."
                )
            }
        }

        val body = value.removePrefix(RUST_MARKER_PREFIX)
        val roleSeparator = body.lastIndexOf(':')
        val lineSeparator = if (roleSeparator > 0) body.lastIndexOf(':', roleSeparator - 1) else -1
        if (roleSeparator <= 0 || lineSeparator <= 0) {
            return ArtifactStableId.Malformed(
                "Malformed RustMarker stable ID; expected " +
                    "'RustMarker:<repository-relative-path>:<one-based-line>:<role>'."
            )
        }

        val rawPath = body.substring(0, lineSeparator)
        val rawLine = body.substring(lineSeparator + 1, roleSeparator)
        val role = body.substring(roleSeparator + 1)
        val relativePath = normalizeRepositoryRelativePath(rawPath)
            ?: return ArtifactStableId.Malformed(
                "Malformed RustMarker stable ID: the path must be a safe repository-relative path."
            )
        val line = rawLine.toIntOrNull()
            ?: return ArtifactStableId.Malformed("Malformed RustMarker stable ID: line '$rawLine' is not an integer.")
        if (line < 1) {
            return ArtifactStableId.Malformed("Malformed RustMarker stable ID: line must be one-based.")
        }
        if (role.isBlank() || role.any { it == '\r' || it == '\n' || it == '\u0000' }) {
            return ArtifactStableId.Malformed("Malformed RustMarker stable ID: role is missing or invalid.")
        }

        return ArtifactStableId.RustMarker(relativePath, line, role)
    }

    fun normalizeRepositoryRelativePath(value: String): String? {
        if (value.isBlank() || value.any { it == '\u0000' || it == '\r' || it == '\n' }) {
            return null
        }
        val portable = value.replace('\\', '/')
        if (portable.startsWith('/') || portable.matches(Regex("^[A-Za-z]:.*"))) {
            return null
        }
        val segments = portable.split('/')
        if (segments.any { it.isBlank() || it == "." || it == ".." || ':' in it }) {
            return null
        }
        return segments.joinToString("/")
    }

    fun resolveContainedPath(root: Path, repositoryRelativePath: String): Path? {
        val relativePath = normalizeRepositoryRelativePath(repositoryRelativePath) ?: return null
        return try {
            val normalizedRoot = root.toAbsolutePath().normalize()
            val resolved = relativePath.split('/').fold(normalizedRoot) { current, segment ->
                current.resolve(segment)
            }.normalize()
            resolved.takeIf { it != normalizedRoot && it.startsWith(normalizedRoot) }
        } catch (_: InvalidPathException) {
            null
        }
    }

    fun isSourceLineInRange(oneBasedLine: Int, lineCount: Int): Boolean =
        oneBasedLine in 1..lineCount

    fun safeExternalLinks(values: List<String>): List<String> = values.filter { value ->
        if (value != value.trim() || value.any { it == '\r' || it == '\n' }) {
            return@filter false
        }
        try {
            val uri = URI(value)
            uri.scheme?.lowercase() in setOf("http", "https") &&
                !uri.host.isNullOrBlank() &&
                uri.userInfo == null
        } catch (_: Exception) {
            false
        }
    }.distinct()

    private const val RUST_MARKER_PREFIX = "RustMarker:"
    private val JAVA_STYLE_KINDS = setOf(
        "Annotation",
        "Class",
        "Constructor",
        "Enum",
        "Field",
        "Interface",
        "Method",
        "Package"
    )
    private val RUST_SYMBOL_KINDS = RustTraceParser.ItemKind.entries.map { it.elementType }.toSet() - JAVA_STYLE_KINDS
}
