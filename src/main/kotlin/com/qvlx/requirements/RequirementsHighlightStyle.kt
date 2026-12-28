package com.qvlx.requirements

import com.intellij.ui.JBColor
import java.awt.Color

/** Editor styling shared by language-specific annotators. */
object RequirementsHighlightStyle {
    val REQUIREMENTS_BACKGROUND = JBColor(
        Color(232, 255, 232),  // Light green for light theme
        Color(40, 55, 40)       // Dark green for dark theme
    )
}
