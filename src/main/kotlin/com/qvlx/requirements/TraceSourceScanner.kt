package com.qvlx.requirements

import com.intellij.openapi.extensions.ExtensionPointName
import com.intellij.openapi.project.Project

/**
 * Language-specific source of trace elements.
 *
 * Implementations are registered from optional plugin descriptors so that the
 * plugin core loads in IDEs without Java (for example RustRover) and language
 * support activates only when the corresponding language plugin is present.
 * [scan] is called inside a smart-mode read action.
 */
interface TraceSourceScanner {
    fun scan(project: Project, config: RequirementsScanner.ScanConfig): List<RequirementsScanner.CodeElementInfo>

    /** Returns whether a change to [path] can alter this scanner's results. */
    fun isRelevantPath(path: String): Boolean

    companion object {
        val EP_NAME: ExtensionPointName<TraceSourceScanner> =
            ExtensionPointName.create("com.qvlx.requirements.traceSourceScanner")
    }
}
