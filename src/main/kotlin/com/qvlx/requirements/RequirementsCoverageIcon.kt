package com.qvlx.requirements

import java.awt.Color
import java.awt.Component
import java.awt.Font
import java.awt.Graphics
import javax.swing.Icon

/**
 * Composite icon showing both coverage status and criticality level
 */
class RequirementsCoverageIcon(
    private val coverageLevel: RequirementsCoverageCalculator.CoverageLevel,
    private val criticalityLevel: RequirementsCoverageCalculator.CriticalityLevel
) : Icon {

    override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
        val g2d = g.create() as java.awt.Graphics2D
        g2d.setRenderingHint(
            java.awt.RenderingHints.KEY_ANTIALIASING,
            java.awt.RenderingHints.VALUE_ANTIALIAS_ON
        )

        // Draw coverage square (left side)
        g2d.color = coverageLevel.color
        g2d.fillRect(x, y, 8, 16)

        // Draw criticality badge (right side)
        g2d.color = criticalityLevel.color
        g2d.fillRect(x + 8, y, 8, 16)

        // Draw criticality letter
        g2d.color = Color.WHITE
        g2d.font = Font("Arial", Font.BOLD, 9)
        val label = badgeLabel(criticalityLevel)
        val metrics = g2d.fontMetrics
        val labelWidth = metrics.stringWidth(label)
        val labelX = x + 8 + (8 - labelWidth) / 2
        val labelY = y + ((16 - metrics.height) / 2) + metrics.ascent
        g2d.drawString(label, labelX, labelY)

        g2d.dispose()
    }

    override fun getIconWidth(): Int = 16

    override fun getIconHeight(): Int = 16

    companion object {
        fun badgeLabel(criticality: RequirementsCoverageCalculator.CriticalityLevel): String {
            if (criticality.state == RequirementsCoverageCalculator.ClassificationState.MISSING) return "?"
            if (criticality.state == RequirementsCoverageCalculator.ClassificationState.INVALID) return "!"
            val label = criticality.label.trim()
            if (label.length <= 2) return label
            val suffix = label.substringAfterLast(' ', label)
            return if (suffix.length <= 2) suffix else suffix.take(1)
        }
    }
}
