package com.qvlx.requirements

import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.net.URI

sealed interface SourceMarkerLocation {
    val relativePath: String
    val line: Int
    val role: String
}

sealed interface ArtifactStableId {
    data class RustMarker(
        override val relativePath: String,
        override val line: Int,
        override val role: String
    ) : ArtifactStableId, SourceMarkerLocation

    data class CppMarker(
        override val relativePath: String,
        override val line: Int,
        override val role: String
    ) : ArtifactStableId, SourceMarkerLocation

    data class Unsupported(val message: String) : ArtifactStableId
    data class Malformed(val message: String) : ArtifactStableId
}

object CiEvidenceNavigation {
    fun parseStableId(value: String): ArtifactStableId {
        val markerPrefix = MARKER_PREFIXES.firstOrNull { value.startsWith(it) }
        if (markerPrefix == null) {
            val kind = value.substringBefore(':', value).takeIf { it.isNotBlank() }
            return if (kind in JAVA_STYLE_KINDS) {
                ArtifactStableId.Unsupported(
                    "Language symbol stable ID '$kind' is not supported for external report navigation; " +
                        "source symbols are not resolved."
                )
            } else if (kind in RUST_SYMBOL_KINDS) {
                ArtifactStableId.Unsupported(
                    "Rust symbol stable ID '$kind' is not supported for external report navigation; " +
                        "symbols are not resolved. Open the item from the Trace Workspace instead."
                )
            } else {
                ArtifactStableId.Unsupported(
                    "Stable ID format is unsupported; expected " +
                        "'RustMarker:<repository-relative-path>:<one-based-line>:<role>' or " +
                        "'CppMarker:<repository-relative-path>:<one-based-line>:<role>'."
                )
            }
        }

        val markerName = markerPrefix.removeSuffix(":")
        val body = value.removePrefix(markerPrefix)
        val roleSeparator = body.lastIndexOf(':')
        val lineSeparator = if (roleSeparator > 0) body.lastIndexOf(':', roleSeparator - 1) else -1
        if (roleSeparator <= 0 || lineSeparator <= 0) {
            return ArtifactStableId.Malformed(
                "Malformed $markerName stable ID; expected " +
                    "'$markerName:<repository-relative-path>:<one-based-line>:<role>'."
            )
        }

        val rawPath = body.substring(0, lineSeparator)
        val rawLine = body.substring(lineSeparator + 1, roleSeparator)
        val role = body.substring(roleSeparator + 1)
        val relativePath = normalizeRepositoryRelativePath(rawPath)
            ?: return ArtifactStableId.Malformed(
                "Malformed $markerName stable ID: the path must be a safe repository-relative path."
            )
        val line = rawLine.toIntOrNull()
            ?: return ArtifactStableId.Malformed("Malformed $markerName stable ID: line '$rawLine' is not an integer.")
        if (line < 1) {
            return ArtifactStableId.Malformed("Malformed $markerName stable ID: line must be one-based.")
        }
        if (role.isBlank() || role.any { it == '\r' || it == '\n' || it == '\u0000' }) {
            return ArtifactStableId.Malformed("Malformed $markerName stable ID: role is missing or invalid.")
        }

        return if (markerPrefix == RUST_MARKER_PREFIX) {
            ArtifactStableId.RustMarker(relativePath, line, role)
        } else {
            ArtifactStableId.CppMarker(relativePath, line, role)
        }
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
    private const val CPP_MARKER_PREFIX = "CppMarker:"
    private val MARKER_PREFIXES = listOf(RUST_MARKER_PREFIX, CPP_MARKER_PREFIX)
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
