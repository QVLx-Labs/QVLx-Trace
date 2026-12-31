package com.qvlx.requirements

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.editor.colors.EditorColors
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.editor.markup.RangeHighlighter
import com.intellij.openapi.roots.ModuleRootEvent
import com.intellij.openapi.roots.ModuleRootListener
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.psi.*
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.table.JBTable
import com.intellij.util.Alarm
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.KeyEvent
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.DefaultTableModel

/**
 * QVLx Trace tool window with coverage metrics,
 * search/filter capabilities, and bidirectional navigation
 */
class RequirementsToolWindowContent(private val project: Project) : Disposable {
    companion object {
        private const val AUTO_REFRESH_DELAY_MILLIS = 700
    }

    private val tableModel = object : DefaultTableModel(
        arrayOf("Element", "Type", "Requirements", "Jira Links", "Classification", "Traceability", "Class %", "Attention", "Baseline"),
        0
    ) {
        override fun isCellEditable(row: Int, column: Int): Boolean = false
    }

    private val table = JBTable(tableModel)
    private val matrixModel = object : DefaultTableModel(
        arrayOf("Requirement", "Implementations", "Locations", "Classifications", "External links", "Review state"),
        0
    ) {
        override fun isCellEditable(row: Int, column: Int): Boolean = false
    }
    private val matrixTable = JBTable(matrixModel)
    private val reviewModel = object : DefaultTableModel(
        arrayOf("Priority", "Attention", "Element", "Type", "Requirement IDs", "Classification"),
        0
    ) {
        override fun isCellEditable(row: Int, column: Int): Boolean = false
    }
    private val reviewTable = JBTable(reviewModel)
    private val workspaceTabs = JTabbedPane()
    private val entries = mutableListOf<RequirementsScanner.CodeElementInfo>()
    private val filteredEntries = mutableListOf<RequirementsScanner.CodeElementInfo>()
    private val classCoverage = mutableMapOf<String, RequirementsScanner.ClassCoverageInfo>()
    private val entriesById = mutableMapOf<String, RequirementsScanner.CodeElementInfo>()
    private val reviewArtifactIds = mutableListOf<String?>()
    private var traceAnalysis: TraceAnalysis? = null
    private var baselineDiff: TraceBaselineDiff? = null
    private var navigationHighlighter: RangeHighlighter? = null
    private var scanLifecycle = RequirementsScanLifecycle.State()
    private var scanInProgress = false
    private var lastUpdatedAt: java.time.Instant? = null
    private var disposed = false
    private var lastRefreshFailed = false
    private var pendingEntryNavigation: EntryNavigationRequest? = null
    private var pendingNavigationRefreshAttempted = false
    @Volatile private var relevantVfsBatch = false
    private val autoRefreshAlarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)
    private val scanStatus = JLabel("Not scanned")
    private val exportButton = JButton("Export CSV")
    private val exportJsonButton = JButton("Export JSON")
    private val baselineButton = JButton("Capture baseline")
    private val ciEvidencePanel = CiEvidencePanel(
        project,
        exportProjectEvidence = { exportReport(json = true) },
        findProjectEntries = { stableId ->
            entries.filter { entryId(it) == stableId }
        }
    )

    private data class EntryNavigationRequest(
        val elementName: String,
        val includeTests: Boolean,
        val includeFields: Boolean,
        val includePrivate: Boolean,
        val isProjectSource: Boolean
    )

    // Search and filter components
    private val searchField = JTextField(20)
    private val coverageFilter = JComboBox(arrayOf("All", "Full Coverage", "Partial Coverage", "No Coverage"))
    private val criticalityFilter = JComboBox<RequirementsViewLogic.ClassificationOption>()
    private val attentionOnly = JCheckBox("Attention only")
    private val includePrivate = JCheckBox("Private members")
    private val includeTests = JCheckBox("Tests")
    private val includeFields = JCheckBox("Fields")
    private val showAnalytics = JCheckBox("Analytics", true)
    private val dashboardPanel = JPanel()
    private lateinit var analyticsAndTable: JSplitPane

    init {
        installRefreshListeners()
    }

    fun getContent(): JComponent {
        val panel = JPanel(BorderLayout())

        val toolbarScroll = JBScrollPane(createToolbar())
        toolbarScroll.border = BorderFactory.createEmptyBorder()
        toolbarScroll.verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER
        toolbarScroll.horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED
        panel.add(toolbarScroll, BorderLayout.NORTH)

        // Configure table with custom renderer
        table.setDefaultEditor(Any::class.java, null)
        table.setDefaultRenderer(Any::class.java, RequirementsTableCellRenderer())
        table.rowHeight = 30
        table.autoResizeMode = JTable.AUTO_RESIZE_ALL_COLUMNS
        table.autoCreateRowSorter = true
        table.accessibleContext.accessibleName = "Requirements traceability code elements"
        configureReviewTables()

        table.toolTipText = "Click an Element row to open its current source location"
        table.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                handleTableClick(e)
            }
        })

        val analyticsScroll = JBScrollPane(createMetricsPanel())
        analyticsScroll.border = BorderFactory.createEmptyBorder()
        analyticsScroll.verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
        analyticsScroll.horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        analyticsScroll.minimumSize = Dimension(0, 0)
        analyticsScroll.preferredSize = Dimension(0, 230)

        analyticsAndTable = JSplitPane(
            JSplitPane.VERTICAL_SPLIT,
            analyticsScroll,
            createWorkspace()
        )
        analyticsAndTable.resizeWeight = 0.0
        analyticsAndTable.dividerSize = 5
        analyticsAndTable.border = BorderFactory.createEmptyBorder()
        SwingUtilities.invokeLater { analyticsAndTable.dividerLocation = 230 }
        panel.add(analyticsAndTable, BorderLayout.CENTER)

        showAnalytics.addActionListener {
            analyticsScroll.isVisible = showAnalytics.isSelected
            if (showAnalytics.isSelected) {
                analyticsAndTable.dividerLocation =
                    analyticsAndTable.minimumDividerLocation.coerceAtLeast(230)
            } else {
                analyticsAndTable.dividerLocation = 0
            }
            analyticsAndTable.revalidate()
        }

        // Initial load
        refreshRequirementsTable()

        return panel
    }

    private fun createWorkspace(): JComponent {
        workspaceTabs.accessibleContext.accessibleName = "Requirements review workspace"
        workspaceTabs.addTab("Code Elements", JBScrollPane(table))
        workspaceTabs.addTab("Requirement Matrix", JBScrollPane(matrixTable))
        workspaceTabs.addTab("Review Queue", JBScrollPane(reviewTable))
        workspaceTabs.addTab("CI Evidence", ciEvidencePanel.component)
        return workspaceTabs
    }

    private fun configureReviewTables() {
        listOf(matrixTable, reviewTable).forEach { reviewTable ->
            reviewTable.rowHeight = 30
            reviewTable.autoCreateRowSorter = true
            reviewTable.autoResizeMode = JTable.AUTO_RESIZE_ALL_COLUMNS
        }
        matrixTable.accessibleContext.accessibleName = "Bidirectional requirement trace matrix"
        reviewTable.accessibleContext.accessibleName = "Traceability evidence review queue"
        installKeyboardActions()

        matrixTable.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                handleMatrixClick(e)
            }
        })
        reviewTable.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                handleReviewClick(e)
            }
        })
    }

    private fun createToolbar(): JPanel {
        val toolbar = JPanel()
        toolbar.layout = BoxLayout(toolbar, BoxLayout.Y_AXIS)
        toolbar.border = JBUI.Borders.empty(5)

        // First row: Refresh and search
        val row1 = JPanel(FlowLayout(FlowLayout.LEFT))

        val refreshButton = JButton("Refresh")
        refreshButton.addActionListener { refreshRequirementsTable() }
        row1.add(refreshButton)
        scanStatus.accessibleContext.accessibleName = "Requirements scan status"
        row1.add(scanStatus)

        row1.add(JLabel("  Search:"))
        searchField.toolTipText = "Search by element name, requirement ID, or description"
        searchField.addActionListener { applyFilters() }
        searchField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = applyFilters()
            override fun removeUpdate(e: DocumentEvent) = applyFilters()
            override fun changedUpdate(e: DocumentEvent) = applyFilters()
        })
        row1.add(searchField)

        val searchButton = JButton("Search")
        searchButton.addActionListener { applyFilters() }
        row1.add(searchButton)

        val clearButton = JButton("Clear")
        clearButton.addActionListener {
            searchField.text = ""
            coverageFilter.selectedIndex = 0
            criticalityFilter.selectedIndex = 0
            attentionOnly.isSelected = false
            applyFilters()
        }
        row1.add(clearButton)
        row1.add(showAnalytics)

        toolbar.add(row1)

        // Second row: Filters
        val row2 = JPanel(FlowLayout(FlowLayout.LEFT))

        row2.add(JLabel("  Coverage:"))
        coverageFilter.addActionListener { applyFilters() }
        row2.add(coverageFilter)

        row2.add(JLabel("  Classification:"))
        criticalityFilter.addActionListener { applyFilters() }
        row2.add(criticalityFilter)

        exportButton.toolTipText = "Export the currently filtered traceability report as CSV"
        exportButton.addActionListener { exportReport() }
        row2.add(exportButton)

        exportJsonButton.toolTipText = "Export versioned evidence for CI and downstream review"
        exportJsonButton.addActionListener { exportReport(json = true) }
        row2.add(exportJsonButton)

        baselineButton.toolTipText = "Persist a point-in-time trace fingerprint snapshot for change review"
        baselineButton.addActionListener { captureBaseline() }
        row2.add(baselineButton)

        toolbar.add(row2)

        // Scope and priority
        val row3 = JPanel(FlowLayout(FlowLayout.LEFT))
        row3.add(JLabel("Scan scope:"))
        listOf(includePrivate, includeTests, includeFields).forEach { checkbox ->
            checkbox.addActionListener { refreshRequirementsTable() }
            row3.add(checkbox)
        }
        attentionOnly.addActionListener { applyFilters() }
        row3.add(JSeparator(SwingConstants.VERTICAL))
        row3.add(attentionOnly)
        row3.add(JLabel("  Navigate: row → code  •  link → browser"))
        toolbar.add(row3)

        return toolbar
    }

    private fun createMetricsPanel(): JPanel {
        dashboardPanel.layout = BoxLayout(dashboardPanel, BoxLayout.Y_AXIS)
        dashboardPanel.border = JBUI.Borders.empty(8)
        return dashboardPanel
    }

    private fun handleTableClick(e: MouseEvent) {
        val point: Point = e.point
        val viewRow = table.rowAtPoint(point)
        val column = table.columnAtPoint(point)
        val modelRow = RequirementsViewLogic.modelRowForView(viewRow, table::convertRowIndexToModel)

        if (modelRow != null && modelRow < filteredEntries.size) {
            val entry = filteredEntries[modelRow]

            // Column 3 is "Jira Links" - open URL in browser
            if (column == 3) {
                if (entry.jiraUrls.isNotEmpty()) {
                    if (entry.jiraUrls.size == 1) {
                        BrowserUtil.browse(entry.jiraUrls[0])
                    } else {
                        showJiraUrlMenu(entry.jiraUrls, e)
                    }
                }

            } else {
                // Any other column - navigate to code and highlight block
                navigateToCodeAndHighlight(entry)
            }
        }
    }

    private fun handleMatrixClick(e: MouseEvent) {
        val modelRow = RequirementsViewLogic.modelRowForView(
            matrixTable.rowAtPoint(e.point),
            matrixTable::convertRowIndexToModel
        ) ?: return
        val matrixRow = traceAnalysis?.matrix?.getOrNull(modelRow) ?: return
        if (matrixTable.columnAtPoint(e.point) == 4 && matrixRow.externalLinks.isNotEmpty()) {
            if (matrixRow.externalLinks.size == 1) {
                BrowserUtil.browse(matrixRow.externalLinks.first())
            } else {
                showJiraUrlMenu(matrixRow.externalLinks, e, matrixTable)
            }
            return
        }
        val locations = matrixRow.implementations.mapNotNull { entriesById[it.stableId] }
        if (locations.size == 1) {
            navigateToCodeAndHighlight(locations.first())
        } else if (locations.size > 1) {
            val popup = JPopupMenu()
            locations.forEach { location ->
                popup.add(JMenuItem(location.elementName).apply {
                    addActionListener { navigateToCodeAndHighlight(location) }
                })
            }
            popup.show(matrixTable, e.x, e.y)
        }
    }

    private fun handleReviewClick(e: MouseEvent) {
        val modelRow = RequirementsViewLogic.modelRowForView(
            reviewTable.rowAtPoint(e.point),
            reviewTable::convertRowIndexToModel
        ) ?: return
        reviewArtifactIds.getOrNull(modelRow)?.let(entriesById::get)
            ?.let(::navigateToCodeAndHighlight)
    }

    private fun showJiraUrlMenu(urls: List<String>, e: MouseEvent, owner: JComponent = table) {
        val popup = JPopupMenu()
        urls.forEach { url ->
            val item = JMenuItem(url)
            item.addActionListener { BrowserUtil.browse(url) }
            popup.add(item)
        }
        popup.show(owner, e.x, e.y)
    }

    private fun navigateToCodeAndHighlight(entry: RequirementsScanner.CodeElementInfo) {
        ApplicationManager.getApplication().invokeLater {
            ReadAction.run<RuntimeException> {
                val liveElement = entry.elementPointer.element
                    ?.takeIf { it.isValid }
                val liveRange = RequirementsScanner.liveNavigationRange(entry)
                val virtualFile = liveElement?.containingFile?.virtualFile ?: entry.virtualFile
                val startOffset = liveRange?.startOffset ?: entry.startOffset
                val endOffset = liveRange?.endOffset
                    ?: entry.endOffset.coerceAtLeast(startOffset)
                if (virtualFile != null && virtualFile.isValid) {
                    ApplicationManager.getApplication().invokeLater {
                        val fileEditor = FileEditorManager.getInstance(project)
                            .openTextEditor(OpenFileDescriptor(
                                project,
                                virtualFile,
                                startOffset.coerceAtMost(virtualFile.length.toInt())
                            ), true)

                        fileEditor?.let { editor ->
                            val markup = editor.markupModel
                            val scheme = EditorColorsManager.getInstance().globalScheme
                            val attributes = scheme.getAttributes(EditorColors.SEARCH_RESULT_ATTRIBUTES)

                            navigationHighlighter?.dispose()
                            val safeStart = startOffset.coerceIn(0, editor.document.textLength)
                            val safeEnd = endOffset.coerceIn(safeStart, editor.document.textLength)
                            navigationHighlighter = markup.addRangeHighlighter(
                                safeStart,
                                safeEnd,
                                100,
                                attributes,
                                com.intellij.openapi.editor.markup.HighlighterTargetArea.EXACT_RANGE
                            )
                            editor.scrollingModel.scrollToCaret(
                                com.intellij.openapi.editor.ScrollType.CENTER
                            )
                        }
                    }
                } else {
                    ApplicationManager.getApplication().invokeLater {
                        com.intellij.openapi.ui.Messages.showWarningDialog(
                            project,
                            "The source location for ${entry.elementName} is no longer available. Refresh the traceability scan.",
                            "Source Location Changed"
                        )
                    }
                }
            }
        }
    }

    private fun applyFilters() {
        filteredEntries.clear()

        val searchText = searchField.text.lowercase()
        val selectedCoverage = coverageFilter.selectedItem as String
        val selectedCriticality =
            criticalityFilter.selectedItem as? RequirementsViewLogic.ClassificationOption

        filteredEntries.addAll(entries.filter { entry ->
            // Search filter
            val matchesSearch = searchText.isEmpty() ||
                entry.elementName.lowercase().contains(searchText) ||
                entry.requirementIds.any { it.lowercase().contains(searchText) } ||
                entry.description.lowercase().contains(searchText)

            // Coverage filter
            val matchesCoverage = when (selectedCoverage) {
                "Full Coverage" -> entry.coverage == RequirementsCoverageCalculator.CoverageLevel.FULL
                "Partial Coverage" -> entry.coverage == RequirementsCoverageCalculator.CoverageLevel.PARTIAL
                "No Coverage" -> entry.coverage == RequirementsCoverageCalculator.CoverageLevel.NONE
                else -> true
            }

            // Criticality filter
            val matchesCriticality = selectedCriticality?.let {
                RequirementsViewLogic.matchesClassification(
                    it,
                    entry.level.takeIf(String::isNotBlank)?.let { value ->
                        entry.criticality.takeIf { it.isValid }?.baseLabel ?: value
                    },
                    entry.criticality.isValid
                )
            } ?: true

            matchesSearch && matchesCoverage && matchesCriticality &&
                (!attentionOnly.isSelected || attentionFor(entry) != null)
        })

        updateTable()
    }

    private fun updateTable() {
        tableModel.rowCount = 0
        filteredEntries.forEach { entry ->
            // Get class coverage percentage for methods
            val classPercentage = if (entry.elementType == "Method" && entry.parentClassName != null) {
                classCoverage[entry.parentClassName]?.let {
                    String.format("%.0f%%", it.coveragePercentage)
                } ?:                 "—"
            } else {
                "—"
            }

            tableModel.addRow(arrayOf(
                entry.elementName,
                entry.elementType,
                entry.requirementIds.joinToString(", ").ifBlank { "None" },
                entry.jiraUrls.joinToString(", ").ifBlank { "None" },
                classificationDisplay(entry),
                "${entry.coverage.percentage}%",
                classPercentage,
                attentionFor(entry) ?: "Ready for review",
                baselineDiff?.states?.get(entryId(entry))?.label ?: "Not captured"
            ))
        }

        updateMetrics()
    }

    private fun updateMetrics() {
        val stats = calculateStats(filteredEntries)
        val profile = RequirementsComplianceSettings.getInstance(project).profile()
        val attention = filteredEntries.count { attentionFor(it) != null }
        dashboardPanel.removeAll()
        dashboardPanel.add(ComplianceDashboardComponents.banner(
            profile.displayName,
            profile.note,
            profile.classificationName
        ))
        dashboardPanel.add(Box.createVerticalStrut(8))

        val cards = JPanel(GridLayout(1, 5, 8, 0))
        cards.isOpaque = false
        cards.maximumSize = Dimension(Int.MAX_VALUE, 92)
        cards.add(ComplianceDashboardComponents.card(
            "Elements in view", stats.totalElements.toString(), Color(88, 101, 242),
            "scoped scan", "Code elements represented by the current filters"
        ))
        cards.add(ComplianceDashboardComponents.card(
            "Externally linked", stats.fullCoverage.toString(), RequirementsCoverageCalculator.CoverageLevel.FULL.color,
            String.format("%.1f%% of view", stats.fullCoveragePercentage),
            "Elements with at least one resolvable external requirement link"
        ))
        cards.add(ComplianceDashboardComponents.card(
            "Identifier only", stats.partialCoverage.toString(), RequirementsCoverageCalculator.CoverageLevel.PARTIAL.color,
            "trace target present", "Elements with requirement identifiers but no valid external link"
        ))
        cards.add(ComplianceDashboardComponents.card(
            "Needs attention", attention.toString(), RequirementsCoverageCalculator.CoverageLevel.NONE.color,
            "prioritized evidence gaps", "Elements missing trace evidence or required policy fields"
        ))
        val baselineSettings = RequirementsComplianceSettings.getInstance(project)
        val untrustedBaseline = baselineSettings.traceBaseline().isNotEmpty() &&
            !baselineSettings.traceBaselineIsTrusted()
        val mismatchedBaseline = !untrustedBaseline &&
            baselineSettings.traceBaseline().isNotEmpty() &&
            !baselineSettings.baselineContextMatches(currentBaselineContext())
        val drift = baselineDiff?.let { diff ->
            diff.states.count { it.value != TraceChangeState.CURRENT } + diff.removed.size
        }
        cards.add(ComplianceDashboardComponents.card(
            if (untrustedBaseline || mismatchedBaseline) "Baseline context" else "Baseline drift",
            when {
                untrustedBaseline -> "Untrusted"
                mismatchedBaseline -> "Context changed"
                else -> drift?.toString() ?: "—"
            },
            if (untrustedBaseline || mismatchedBaseline) RequirementsCoverageCalculator.CoverageLevel.NONE.color
            else Color(151, 71, 255),
            when {
                untrustedBaseline -> "signature could not be verified"
                mismatchedBaseline -> "scan or profile settings changed"
                else -> drift?.let { "new, changed, or removed" } ?: "no baseline captured"
            },
            if (untrustedBaseline) {
                "The baseline was changed or comes from another IDE trust store; it is not used for comparison"
            } else if (mismatchedBaseline) {
                "Capture a new baseline under the active scan scope and framework policy before comparing"
            } else {
                "Trace drift relative to the last locally authenticated project baseline"
            }
        ))
        dashboardPanel.add(cards)
        dashboardPanel.add(Box.createVerticalStrut(8))
        dashboardPanel.add(ComplianceDashboardComponents.readiness(
            stats.overallPercentage,
            stats.fullCoverage,
            attention,
            profile.displayName
        ))
        dashboardPanel.revalidate()
        dashboardPanel.repaint()
    }

    private fun calculateStats(entries: List<RequirementsScanner.CodeElementInfo>): RequirementsCoverageCalculator.CoverageStats {
        val total = entries.size
        val none = entries.count { it.coverage == RequirementsCoverageCalculator.CoverageLevel.NONE }
        val partial = entries.count { it.coverage == RequirementsCoverageCalculator.CoverageLevel.PARTIAL }
        val full = entries.count { it.coverage == RequirementsCoverageCalculator.CoverageLevel.FULL }

        return RequirementsCoverageCalculator.CoverageStats(total, none, partial, full)
    }

    private fun exportReport(json: Boolean = false) {
        if (!ensureAnalysisIsCurrent("export")) return
        val extension = if (json) "json" else "csv"
        val descriptor = com.intellij.openapi.fileChooser.FileSaverDescriptor(
            "Export QVLx Trace report",
            "Save the filtered traceability report",
            extension
        )
        val destination = com.intellij.openapi.fileChooser.FileChooserFactory.getInstance()
            .createSaveFileDialog(descriptor, project)
            .save(null as com.intellij.openapi.vfs.VirtualFile?, "qvlx-trace.$extension") ?: return
        val settings = RequirementsComplianceSettings.getInstance(project)
        val profile = settings.profile()
        val generatedAt = java.time.Instant.now().toString()
        val scanScope = "private=${includePrivate.isSelected}; tests=${includeTests.isSelected}; " +
            "fields=${includeFields.isSelected}; innerClasses=true; coverage=${coverageFilter.selectedItem}; " +
            "classification=${criticalityFilter.selectedItem}; attentionOnly=${attentionOnly.isSelected}; " +
            "search=${searchField.text}"
        val reportAnalysis = TraceabilityAnalysis.evaluateArtifacts(
            entries.map { traceArtifact(it, profile) },
            TraceEvidencePolicy(
                requireClassification = settings.requireClassification(),
                requireExternalLink = settings.requireExternalLink(),
                requireRationale = settings.requireDescription()
            )
        )
        try {
            val report = if (json) {
                TraceReportBuilder.buildJson(
                    reportAnalysis,
                    TraceReportContext(
                        generatedAt,
                        scanScope,
                        settings.frameworkId(),
                        profile.displayName,
                        settings.exportMetadata()
                    ),
                    baselineDiff?.states.orEmpty(),
                    baselineDiff?.removed.orEmpty(),
                    filteredEntries.map(::entryId).toSet()
                )
            } else {
                TraceReportBuilder.buildCsv(
                    reportAnalysis,
                    TraceReportContext(
                        generatedAt,
                        scanScope,
                        settings.frameworkId(),
                        profile.displayName,
                        settings.exportMetadata()
                    ),
                    baselineDiff?.states.orEmpty(),
                    baselineDiff?.removed.orEmpty(),
                    filteredEntries.map(::entryId).toSet()
                )
            }
            destination.getFile().writeText(
                report,
                Charsets.UTF_8
            )
        } catch (exception: java.io.IOException) {
            com.intellij.openapi.ui.Messages.showErrorDialog(
                project, "Could not write ${if (json) "JSON" else "CSV"} report: ${exception.message}", "Export Failed"
            )
        }
    }

    private fun installRefreshListeners() {
        val connection = project.messageBus.connect(this)
        connection.subscribe(VirtualFileManager.VFS_CHANGES, object : BulkFileListener {
            override fun before(events: List<VFileEvent>) {
                relevantVfsBatch = events.any(::isRelevantSourceChange)
            }

            override fun after(events: List<VFileEvent>) {
                val relevant = relevantVfsBatch || events.any(::isRelevantSourceChange)
                relevantVfsBatch = false
                if (relevant) scheduleAutomaticRefresh()
            }
        })
        connection.subscribe(ModuleRootListener.TOPIC, object : ModuleRootListener {
            override fun rootsChanged(event: ModuleRootEvent) {
                scheduleAutomaticRefresh()
            }
        })
        connection.subscribe(DumbService.DUMB_MODE, object : DumbService.DumbModeListener {
            override fun enteredDumbMode() = invokeOnUiThread(ModalityState.any()) {
                updateScanStatus()
            }

            override fun exitDumbMode() = invokeOnUiThread(ModalityState.nonModal()) {
                if (RequirementsScanLifecycle.isPending(scanLifecycle)) {
                    tryStartLatestScan()
                } else {
                    updateScanStatus()
                }
            }
        })
    }

    private fun isRelevantSourceChange(event: VFileEvent): Boolean {
        val file = event.file ?: return false
        if (!RequirementsScanner.isRelevantSourcePath(event.path)) return false
        val fileIndex = ProjectFileIndex.getInstance(project)
        if (file.isValid && fileIndex.isInContent(file)) return true

        // Creates may not be indexed yet; deletions and move-outs may no longer be indexed.
        val basePath = project.basePath
            ?.replace('\\', '/')
            ?.trimEnd('/')
            ?: return false
        val eventPath = event.path.replace('\\', '/')
        return eventPath == basePath || eventPath.startsWith("$basePath/")
    }

    private fun scheduleAutomaticRefresh() = invokeOnUiThread(ModalityState.any()) {
        if (disposed || project.isDisposed) return@invokeOnUiThread
        autoRefreshAlarm.cancelAllRequests()
        requestScan()
        autoRefreshAlarm.addRequest(
            { if (!disposed && !project.isDisposed) tryStartLatestScan() },
            AUTO_REFRESH_DELAY_MILLIS.toLong(),
            ModalityState.nonModal()
        )
    }

    private fun refreshRequirementsTable() = invokeOnUiThread(ModalityState.nonModal()) {
        if (disposed || project.isDisposed) return@invokeOnUiThread
        autoRefreshAlarm.cancelAllRequests()
        requestScan()
        tryStartLatestScan()
    }

    private fun requestScan() {
        scanLifecycle = RequirementsScanLifecycle.request(scanLifecycle)
        lastRefreshFailed = false
        setAnalysisActionsEnabled(false)
        updateScanStatus()
    }

    private fun tryStartLatestScan() {
        if (disposed || project.isDisposed) return
        if (DumbService.isDumb(project)) {
            updateScanStatus()
            return
        }

        val started = RequirementsScanLifecycle.start(scanLifecycle)
        val generation = started.generation ?: return
        scanLifecycle = started.state
        setAnalysisActionsEnabled(false)
        updateScanStatus()

        val scanConfig = RequirementsScanner.ScanConfig(
            includePrivateMethods = includePrivate.isSelected,
            includeTestClasses = includeTests.isSelected,
            includeFields = includeFields.isSelected,
            includeInnerClasses = true
        )
        val scanAction = ReadAction.nonBlocking<Pair<List<RequirementsScanner.CodeElementInfo>, Map<String, RequirementsScanner.ClassCoverageInfo>>> {
            val scannedEntries = RequirementsScanner.scanProject(project, scanConfig)
                .sortedWith(compareBy<RequirementsScanner.CodeElementInfo> {
                    it.fullyQualifiedName
                }.thenBy { it.elementType })
            val classStats = RequirementsScanner.calculateClassCoverage(scannedEntries)
            Pair(scannedEntries, classStats)
        }
            .inSmartMode(project)
            .withDocumentsCommitted(project)
            .coalesceBy(this)
            .expireWith(this)
            .finishOnUiThread(ModalityState.nonModal()) { result ->
                finishScan(generation, result)
            }
            .submit(AppExecutorUtil.getAppExecutorService())
        scanAction.onError {
            invokeOnUiThread(ModalityState.nonModal()) {
                if (!disposed && !project.isDisposed) failScan(generation)
            }
        }
    }

    private fun finishScan(
        generation: Long,
        result: Pair<List<RequirementsScanner.CodeElementInfo>, Map<String, RequirementsScanner.ClassCoverageInfo>>
    ) {
        if (disposed || project.isDisposed) return
        val accepted = RequirementsScanLifecycle.shouldAccept(scanLifecycle, generation)
        scanLifecycle = RequirementsScanLifecycle.finish(scanLifecycle, generation, accepted)
        if (accepted) {
            entries.clear()
            entries.addAll(result.first)
            classCoverage.clear()
            classCoverage.putAll(result.second)
            val profile = RequirementsComplianceSettings.getInstance(project).profile()
            rebuildTraceAnalysis(profile)
            tableModel.setColumnIdentifiers(
                arrayOf(
                    "Element", "Type", "Requirements", "Jira Links",
                    profile.classificationName, "Traceability", "Class %",
                    "Attention", "Baseline"
                )
            )
            val selected = criticalityFilter.selectedItem
                as? RequirementsViewLogic.ClassificationOption
            criticalityFilter.removeAllItems()
            val options = RequirementsViewLogic.classificationOptions(
                profile.classificationName,
                profile.classifications.map { it.label }
            )
            options.forEach(criticalityFilter::addItem)
            criticalityFilter.selectedItem = options.firstOrNull {
                it.value == selected?.value &&
                    it.unspecified == selected?.unspecified &&
                    it.invalid == selected?.invalid
            } ?: options.first()
            applyFilters()
            lastUpdatedAt = java.time.Instant.now()
            lastRefreshFailed = false
            setAnalysisActionsEnabled(true)
            updateScanStatus()
            continuePendingEntryNavigation()
        }

        if (RequirementsScanLifecycle.isPending(scanLifecycle)) {
            tryStartLatestScan()
        }
    }

    private fun failScan(generation: Long) {
        val superseded = scanLifecycle.latestRequestGeneration != generation
        scanLifecycle = RequirementsScanLifecycle.finish(scanLifecycle, generation, false)
        if (superseded) {
            tryStartLatestScan()
        } else {
            lastRefreshFailed = true
            updateScanStatus()
        }
    }

    private fun updateScanStatus() {
        if (disposed) return
        val updated = lastUpdatedAt?.let {
            java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")
                .withZone(java.time.ZoneId.systemDefault())
                .format(it)
        }
        scanStatus.text = when {
            lastRefreshFailed ->
                "Stale — refresh failed; press Refresh${updated?.let { " (last: $it)" }.orEmpty()}"
            DumbService.isDumb(project) && RequirementsScanLifecycle.isPending(scanLifecycle) ->
                "Stale — waiting for indexing${updated?.let { " (last: $it)" }.orEmpty()}"
            scanLifecycle.activeGeneration != null &&
                scanLifecycle.latestRequestGeneration > scanLifecycle.activeGeneration!! ->
                "Refreshing — newer changes pending${updated?.let { " (last: $it)" }.orEmpty()}"
            scanLifecycle.activeGeneration != null ->
                "Refreshing…${updated?.let { " (last: $it)" }.orEmpty()}"
            RequirementsScanLifecycle.isPending(scanLifecycle) ->
                "Stale — refresh scheduled${updated?.let { " (last: $it)" }.orEmpty()}"
            updated != null -> "Updated $updated"
            else -> "Not scanned"
        }
        scanStatus.toolTipText = scanStatus.text
    }

    private fun invokeOnUiThread(modalityState: ModalityState, action: () -> Unit) {
        val application = ApplicationManager.getApplication()
        if (application.isDispatchThread && modalityState.accepts(ModalityState.current())) {
            action()
        } else {
            application.invokeLater(action, modalityState)
        }
    }

    private fun rebuildTraceAnalysis(profile: ComplianceFrameworks.Profile) {
        entriesById.clear()
        val artifacts = entries.map { entry ->
            val artifact = traceArtifact(entry, profile)
            entriesById[artifact.stableId] = entry
            artifact
        }
        val settings = RequirementsComplianceSettings.getInstance(project)
        traceAnalysis = TraceabilityAnalysis.evaluateArtifacts(
            artifacts,
            TraceEvidencePolicy(
                requireClassification = settings.requireClassification(),
                requireExternalLink = settings.requireExternalLink(),
                requireRationale = settings.requireDescription()
            )
        )
        val baseline = settings.traceBaseline()
        baselineDiff = if (baseline.isEmpty() ||
            !settings.traceBaselineIsTrusted() ||
            !settings.baselineContextMatches(currentBaselineContext())
        ) {
            null
        } else {
            TraceBaseline.compare(artifacts, baseline)
        }
        updateTraceWorkspace()
    }

    private fun updateTraceWorkspace() {
        val analysis = traceAnalysis ?: return
        matrixModel.rowCount = 0
        analysis.matrix.forEach { row ->
            matrixModel.addRow(arrayOf<Any>(
                row.requirementId,
                row.implementations.size,
                row.implementations.joinToString("; ") { it.displayName },
                buildList {
                    if (row.classifications.isNotEmpty()) {
                        add(row.classifications.joinToString(", "))
                    }
                    if (row.invalidClassifications.isNotEmpty()) {
                        add("Invalid: ${row.invalidClassifications.joinToString(", ")}")
                    }
                }.joinToString(" | ").ifBlank { "Unspecified" },
                row.externalLinks.joinToString("; ").ifBlank { "None" },
                when {
                    row.hasConflict -> "Conflicting classifications"
                    row.invalidClassifications.isNotEmpty() -> "Invalid classification requires review"
                    !row.isExternallyLinked -> "External link needed"
                    else -> "Linked for review"
                }
            ))
        }

        reviewModel.rowCount = 0
        reviewArtifactIds.clear()
        analysis.reviewQueue.forEach { (artifact, issue) ->
            reviewArtifactIds += artifact.stableId
            reviewModel.addRow(arrayOf<Any>(
                issue.kind.priority,
                issue.message,
                artifact.displayName,
                artifact.elementType,
                artifact.requirementIds.joinToString(", ").ifBlank { "None" },
                artifact.classification?.ifBlank { "?" } ?: "?"
            ))
        }
        baselineDiff?.removed.orEmpty().forEach { removed ->
            reviewArtifactIds += null
            reviewModel.addRow(arrayOf<Any>(
                TraceIssueKind.MISSING_TRACE.priority,
                "Removed since baseline",
                removed.stableId.substringAfter(':'),
                removed.stableId.substringBefore(':'),
                "Unavailable in current scan",
                "—"
            ))
        }
        val reviewCount = analysis.reviewQueue.size + (baselineDiff?.removed?.size ?: 0)
        workspaceTabs.setTitleAt(0, "Code Elements (${entries.size})")
        workspaceTabs.setTitleAt(1, "Requirement Matrix (${analysis.matrix.size})")
        workspaceTabs.setTitleAt(2, "Review Queue ($reviewCount)")
    }

    private fun traceArtifact(
        entry: RequirementsScanner.CodeElementInfo,
        profile: ComplianceFrameworks.Profile
    ): TraceArtifact {
        val rawClassification = entry.level.trim().takeIf(String::isNotEmpty)
        val profileClassification = rawClassification?.let(profile::classify)
        val classificationIsValid = profileClassification != null &&
            profileClassification.rank != Int.MAX_VALUE
        val classification = if (classificationIsValid) profileClassification?.label else rawClassification
        return TraceArtifact(
            stableId = entryId(entry),
            displayName = entry.elementName,
            elementType = entry.elementType,
            requirementIds = entry.requirementIds.map(String::trim).filter(String::isNotEmpty),
            externalLinks = entry.jiraUrls,
            requirementLinks = entry.requirementLinks,
            classification = classification,
            classificationDescription = if (classificationIsValid) {
                profileClassification!!.description
            } else "",
            classificationIsValid = rawClassification == null || classificationIsValid,
            rationale = entry.description,
            hasAnnotation = entry.hasRequirements,
            parentClassName = entry.parentClassName,
            coverage = entry.coverage
        )
    }

    private fun installKeyboardActions() {
        installOpenAction(table) {
            selectedEntry(table)?.let(::navigateToCodeAndHighlight)
        }
        installOpenAction(reviewTable) {
            selectedEntry(reviewTable)?.let(::navigateToCodeAndHighlight)
        }
        installOpenAction(matrixTable) {
            selectedMatrixRow()?.implementations?.firstOrNull()?.let { artifact ->
                entriesById[artifact.stableId]?.let(::navigateToCodeAndHighlight)
            }
        }
        installLinkAction(table) {
            selectedEntry(table)?.jiraUrls?.firstOrNull()?.let(BrowserUtil::browse)
        }
        installLinkAction(matrixTable) {
            selectedMatrixRow()?.externalLinks?.firstOrNull()?.let(BrowserUtil::browse)
        }
    }

    private fun installOpenAction(target: JTable, open: () -> Unit) {
        val actionKey = "open-trace"
        target.getInputMap(JComponent.WHEN_FOCUSED)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), actionKey)
        target.actionMap.put(actionKey, object : AbstractAction() {
            override fun actionPerformed(e: java.awt.event.ActionEvent) = open()
        })
    }

    private fun installLinkAction(target: JTable, open: () -> Unit) {
        val actionKey = "open-external-trace"
        target.getInputMap(JComponent.WHEN_FOCUSED)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_L, java.awt.event.InputEvent.CTRL_DOWN_MASK), actionKey)
        target.actionMap.put(actionKey, object : AbstractAction() {
            override fun actionPerformed(e: java.awt.event.ActionEvent) = open()
        })
    }

    private fun selectedEntry(target: JTable): RequirementsScanner.CodeElementInfo? {
        val modelRow = RequirementsViewLogic.modelRowForView(
            target.selectedRow,
            target::convertRowIndexToModel
        ) ?: return null
        return when (target) {
            table -> filteredEntries.getOrNull(modelRow)
            reviewTable -> reviewArtifactIds.getOrNull(modelRow)?.let(entriesById::get)
            else -> null
        }
    }

    private fun selectedMatrixRow(): TraceMatrixRow? {
        val modelRow = RequirementsViewLogic.modelRowForView(
            matrixTable.selectedRow,
            matrixTable::convertRowIndexToModel
        ) ?: return null
        return traceAnalysis?.matrix?.getOrNull(modelRow)
    }

    private fun entryId(entry: RequirementsScanner.CodeElementInfo) =
        "${entry.elementType}:${entry.fullyQualifiedName}"

    private fun captureBaseline() {
        if (!ensureAnalysisIsCurrent("capture a baseline")) return
        val analysis = traceAnalysis ?: return
        val settings = RequirementsComplianceSettings.getInstance(project)
        if (settings.traceBaseline().isNotEmpty() &&
            com.intellij.openapi.ui.Messages.showYesNoDialog(
                project,
                "Replace the existing trace baseline with the current scan?",
                "Capture Trace Baseline",
                com.intellij.openapi.ui.Messages.getQuestionIcon()
            ) != com.intellij.openapi.ui.Messages.YES
        ) {
            return
        }
        val capturedAt = java.time.Instant.now().toString()
        settings.captureTraceBaseline(
            TraceBaseline.capture(analysis.artifacts),
            capturedAt,
            currentBaselineContext()
        )
        baselineDiff = TraceBaselineDiff(
            analysis.artifacts.associate { it.stableId to TraceChangeState.CURRENT },
            emptyList()
        )
        updateTable()
    }

    private fun currentBaselineContext(): String {
        val settings = RequirementsComplianceSettings.getInstance(project)
        val profile = settings.profile()
        return listOf(
            "schema=5",
            "framework=${profile.id}",
            "labels=${profile.classifications.joinToString("|") { it.label }}",
            "classificationRequired=${settings.requireClassification()}",
            "linkRequired=${settings.requireExternalLink()}",
            "rationaleRequired=${settings.requireDescription()}",
            "private=${includePrivate.isSelected}",
            "tests=${includeTests.isSelected}",
            "fields=${includeFields.isSelected}",
            "innerClasses=true"
        ).joinToString(";")
    }

    private fun setAnalysisActionsEnabled(enabled: Boolean) {
        scanInProgress = !enabled
        ciEvidencePanel.setProjectScanInProgress(!enabled)
        exportButton.isEnabled = enabled
        exportJsonButton.isEnabled = enabled
        baselineButton.isEnabled = enabled
        exportButton.toolTipText = if (enabled) {
            "Export the currently filtered traceability report as CSV"
        } else {
            "Unavailable while the trace analysis is refreshing"
        }
        exportJsonButton.toolTipText = if (enabled) {
            "Export versioned evidence for CI and downstream review"
        } else {
            "Unavailable while the trace analysis is refreshing"
        }
        baselineButton.toolTipText = if (enabled) {
            "Persist a point-in-time trace fingerprint snapshot for change review"
        } else {
            "Unavailable while the trace analysis is refreshing"
        }
    }

    private fun ensureAnalysisIsCurrent(action: String): Boolean {
        if (!RequirementsViewLogic.mayUseAnalysis(scanInProgress, traceAnalysis != null)) {
            com.intellij.openapi.ui.Messages.showInfoMessage(
                project,
                "Wait for the trace analysis to finish before you $action.",
                "Trace Analysis Refreshing"
            )
            return false
        }
        return true
    }

    fun refresh() = refreshRequirementsTable()

    override fun dispose() {
        disposed = true
        autoRefreshAlarm.cancelAllRequests()
        ciEvidencePanel.dispose()
        navigationHighlighter?.dispose()
        navigationHighlighter = null
        pendingEntryNavigation = null
        RequirementsToolWindowFactory.clearInstance(project, this)
    }

    /**
     * Navigate to a specific entry in the table by element name
     * Called from gutter icon click handler
     */
    fun navigateToEntry(
        elementName: String,
        includeTests: Boolean = false,
        includeFields: Boolean = false,
        includePrivate: Boolean = false,
        isProjectSource: Boolean = true
    ) {
        ApplicationManager.getApplication().invokeLater {
            pendingEntryNavigation = EntryNavigationRequest(
                elementName,
                includeTests,
                includeFields,
                includePrivate,
                isProjectSource
            )
            pendingNavigationRefreshAttempted = false
            workspaceTabs.selectedIndex = 0
            continuePendingEntryNavigation()
        }
    }

    private fun continuePendingEntryNavigation() {
        val request = pendingEntryNavigation ?: return
        if (!request.isProjectSource) {
            pendingEntryNavigation = null
            return
        }
        if (scanInProgress) return

        var scopeChanged = false
        if (request.includePrivate && !includePrivate.isSelected) {
            includePrivate.isSelected = true
            scopeChanged = true
        }
        if (request.includeTests && !includeTests.isSelected) {
            includeTests.isSelected = true
            scopeChanged = true
        }
        if (request.includeFields && !includeFields.isSelected) {
            includeFields.isSelected = true
            scopeChanged = true
        }
        if (scopeChanged) {
            pendingNavigationRefreshAttempted = true
            refreshRequirementsTable()
            return
        }

        val scannedIds = entries.map { it.fullyQualifiedName }
        val visibleIds = filteredEntries.map { it.fullyQualifiedName }
        val disposition = RequirementsViewLogic.navigationDisposition(
            isProjectSource = request.isProjectSource,
            isScanned = RequirementsViewLogic.findExactElementIndex(
                scannedIds,
                entries.map { it.elementName },
                request.elementName
            ) >= 0,
            isVisible = RequirementsViewLogic.findExactElementIndex(
                visibleIds,
                filteredEntries.map { it.elementName },
                request.elementName
            ) >= 0,
            refreshAttempted = pendingNavigationRefreshAttempted
        )
        when (disposition) {
            RequirementsViewLogic.NavigationDisposition.IGNORE -> {
                pendingEntryNavigation = null
                return
            }
            RequirementsViewLogic.NavigationDisposition.RESET_FILTERS_AND_SELECT ->
                clearFiltersForNavigation()
            RequirementsViewLogic.NavigationDisposition.REFRESH -> {
                pendingNavigationRefreshAttempted = true
                refreshRequirementsTable()
                return
            }
            RequirementsViewLogic.NavigationDisposition.NOT_FOUND -> {
                pendingEntryNavigation = null
                com.intellij.openapi.ui.Messages.showWarningDialog(
                    project,
                    "The source element ${request.elementName} is not available in the refreshed traceability scan.",
                    "Source Element Not Found"
                )
                return
            }
            RequirementsViewLogic.NavigationDisposition.SELECT -> Unit
        }

        val modelIndex = RequirementsViewLogic.findExactElementIndex(
            filteredEntries.map { it.fullyQualifiedName },
            filteredEntries.map { it.elementName },
            request.elementName
        )
        if (modelIndex >= 0) {
            val viewIndex = RequirementsViewLogic.viewRowForModel(
                modelIndex,
                table::convertRowIndexToView
            )

            if (viewIndex != null) {
                workspaceTabs.selectedIndex = 0
                table.changeSelection(viewIndex, 0, false, false)
                table.scrollRectToVisible(table.getCellRect(viewIndex, 0, true))
                table.requestFocusInWindow()
                table.repaint()
                pendingEntryNavigation = null
            }
        }
    }

    private fun clearFiltersForNavigation() {
        searchField.text = ""
        coverageFilter.selectedIndex = 0
        if (criticalityFilter.itemCount > 0) {
            criticalityFilter.selectedIndex = 0
        }
        attentionOnly.isSelected = false
        applyFilters()
    }

    private fun attentionFor(entry: RequirementsScanner.CodeElementInfo): String? {
        return traceAnalysis?.issues?.get(entryId(entry))?.firstOrNull()?.message
    }

    private fun classificationDisplay(entry: RequirementsScanner.CodeElementInfo): String =
        when (entry.criticality.state) {
            RequirementsCoverageCalculator.ClassificationState.MISSING -> "?"
            RequirementsCoverageCalculator.ClassificationState.INVALID ->
                "Invalid: ${entry.level}"
            RequirementsCoverageCalculator.ClassificationState.VALID ->
                entry.criticality.label
        }

    /**
     * Custom cell renderer to color-code rows based on coverage and criticality
     */
    private inner class RequirementsTableCellRenderer : DefaultTableCellRenderer() {
        override fun getTableCellRendererComponent(
            table: JTable,
            value: Any?,
            isSelected: Boolean,
            hasFocus: Boolean,
            row: Int,
            column: Int
        ): Component {
            val c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column)
            val modelRow = RequirementsViewLogic.modelRowForView(row, table::convertRowIndexToModel)

            if (modelRow != null && modelRow < filteredEntries.size) {
                val entry = filteredEntries[modelRow]

                if (!isSelected) {
                    // Column 4 is Criticality - use criticality color
                    if (column == 4) {
                        c.background = entry.criticality.color
                        c.foreground = Color.WHITE
                    }
                    // Column 5 is Coverage - use coverage color
                    else if (column == 5) {
                        c.background = entry.coverage.color
                        c.foreground = Color.WHITE
                    }
                    else if (column == 7 && attentionFor(entry) != null) {
                        c.background = Color(255, 237, 213)
                        c.foreground = Color(126, 63, 0)
                    }
                    else if (column == 8 && baselineDiff != null) {
                        when (baselineDiff?.states?.get(entryId(entry))) {
                            TraceChangeState.CHANGED -> {
                                c.background = Color(255, 237, 213)
                                c.foreground = Color(126, 63, 0)
                            }
                            TraceChangeState.NEW -> {
                                c.background = Color(230, 242, 255)
                                c.foreground = Color(30, 90, 150)
                            }
                            else -> {
                                c.background = Color(240, 255, 240)
                                c.foreground = Color.BLACK
                            }
                        }
                    }
                    // Other columns - subtle background based on coverage
                    else {
                        c.background = when (entry.coverage) {
                            RequirementsCoverageCalculator.CoverageLevel.FULL -> Color(240, 255, 240)
                            RequirementsCoverageCalculator.CoverageLevel.PARTIAL -> Color(255, 252, 230)
                            RequirementsCoverageCalculator.CoverageLevel.NONE -> Color(255, 240, 240)
                        }
                        c.foreground = Color.BLACK
                    }
                }
            }

            return c
        }
    }
}
