package com.qvlx.requirements

import java.awt.*
import javax.swing.*

object ComplianceDashboardComponents {
    private fun uiColor(key: String, fallback: Color): Color = UIManager.getColor(key) ?: fallback

    fun textColor(): Color = uiColor("Label.foreground", Color(42, 48, 58))

    fun mutedColor(): Color = uiColor("Label.disabledForeground", Color(112, 120, 133))

    fun surfaceColor(): Color = uiColor("Panel.background", Color(248, 250, 252))

    fun borderColor(): Color = uiColor("Component.borderColor", Color(214, 220, 228))

    fun card(
        title: String,
        value: String,
        accent: Color,
        detail: String,
        tooltip: String
    ): JComponent {
        val valueLabel = JLabel(value)
        valueLabel.font = valueLabel.font.deriveFont(Font.BOLD, 24f)
        valueLabel.foreground = textColor()
        val titleLabel = JLabel(title.uppercase())
        titleLabel.font = titleLabel.font.deriveFont(Font.BOLD, 10f)
        titleLabel.foreground = mutedColor()
        val detailLabel = JLabel(detail)
        detailLabel.foreground = mutedColor()

        val panel = RoundedPanel(accent)
        panel.layout = BorderLayout(0, 4)
        panel.border = BorderFactory.createEmptyBorder(12, 14, 12, 14)
        panel.toolTipText = tooltip
        panel.add(titleLabel, BorderLayout.NORTH)
        panel.add(valueLabel, BorderLayout.CENTER)
        panel.add(detailLabel, BorderLayout.SOUTH)
        return panel
    }

    fun readiness(
        percentage: Double,
        linked: Int,
        attention: Int,
        framework: String
    ): JComponent {
        val panel = RoundedPanel(Color(88, 101, 242))
        panel.layout = BorderLayout(14, 0)
        panel.border = BorderFactory.createEmptyBorder(14, 16, 14, 18)
        val ring = ReadinessRing(percentage)
        ring.preferredSize = Dimension(74, 74)

        val copy = JPanel()
        copy.layout = BoxLayout(copy, BoxLayout.Y_AXIS)
        copy.isOpaque = false
        val eyebrow = JLabel("LIVE TRACEABILITY READINESS")
        eyebrow.font = eyebrow.font.deriveFont(Font.BOLD, 10f)
        eyebrow.foreground = Color(88, 101, 242)
        val heading = JLabel(if (attention == 0) "Evidence posture looks clear" else "$attention items need attention")
        heading.font = heading.font.deriveFont(Font.BOLD, 16f)
        val detail = JLabel("$linked externally linked • $framework")
        detail.foreground = mutedColor()
        copy.add(eyebrow)
        copy.add(Box.createVerticalStrut(5))
        copy.add(heading)
        copy.add(Box.createVerticalStrut(3))
        copy.add(detail)
        panel.add(ring, BorderLayout.WEST)
        panel.add(copy, BorderLayout.CENTER)
        return panel
    }

    fun banner(framework: String, profileNote: String, classificationName: String): JComponent {
        val panel = RoundedPanel(Color(0, 172, 193))
        panel.layout = BorderLayout(12, 3)
        panel.border = BorderFactory.createEmptyBorder(14, 16, 14, 16)

        val icon = JLabel("◎")
        icon.font = icon.font.deriveFont(Font.BOLD, 30f)
        icon.foreground = Color(0, 172, 193)
        val copy = JPanel(GridLayout(2, 1, 0, 3))
        copy.isOpaque = false
        val title = JLabel("${QvlxBrand.COMPANY}  |  $framework  •  $classificationName")
        title.font = title.font.deriveFont(Font.BOLD, 15f)
        val note = JLabel(profileNote)
        note.foreground = mutedColor()
        copy.add(title)
        copy.add(note)
        panel.add(icon, BorderLayout.WEST)
        panel.add(copy, BorderLayout.CENTER)
        panel.add(JLabel("QVLX LABS • REVIEW PLATFORM • NOT A CERTIFICATION CLAIM").apply {
            foreground = mutedColor()
            font = font.deriveFont(Font.BOLD, 9f)
        }, BorderLayout.EAST)
        return panel
    }

    class RoundedPanel(private val accent: Color) : JPanel() {
        init {
            isOpaque = false
        }

        override fun paintComponent(graphics: Graphics) {
            val g = graphics.create() as Graphics2D
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.color = Color(
                (surfaceColor().red * 0.96).toInt(),
                (surfaceColor().green * 0.96).toInt(),
                (surfaceColor().blue * 0.96).toInt(),
                245
            )
            g.fillRoundRect(0, 0, width - 1, height - 1, 18, 18)
            g.color = borderColor()
            g.drawRoundRect(0, 0, width - 1, height - 1, 18, 18)
            g.color = accent
            g.fillRoundRect(0, 0, 5, height - 1, 8, 8)
            g.dispose()
            super.paintComponent(graphics)
        }
    }

    private class ReadinessRing(private val percentage: Double) : JComponent() {
        override fun paintComponent(graphics: Graphics) {
            val g = graphics.create() as Graphics2D
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            val size = minOf(width, height) - 10
            val x = (width - size) / 2
            val y = (height - size) / 2
            g.stroke = BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.color = borderColor()
            g.drawArc(x + 4, y + 4, size - 8, size - 8, 0, 360)
            g.color = when {
                percentage >= 90 -> Color(52, 168, 83)
                percentage >= 60 -> Color(245, 166, 35)
                else -> Color(220, 69, 69)
            }
            g.drawArc(x + 4, y + 4, size - 8, size - 8, 90, -(percentage.coerceIn(0.0, 100.0) * 3.6).toInt())
            g.font = font.deriveFont(Font.BOLD, 15f)
            val text = "${percentage.toInt()}%"
            val metrics = g.fontMetrics
            g.color = textColor()
            g.drawString(text, (width - metrics.stringWidth(text)) / 2, height / 2 + metrics.ascent / 3)
            g.dispose()
        }
    }
}
