package com.qvlx.requirements

import com.intellij.openapi.Disposable
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.util.Computable
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.util.ui.JBUI
import com.qvlx.traceevidence.TraceEvidenceArtifact
import com.qvlx.traceevidence.TraceEvidenceExitCode
import com.qvlx.traceevidence.TraceEvidenceVerificationResult
import java.awt.BorderLayout
import java.awt.Component
import java.awt.FlowLayout
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong
import javax.swing.BorderFactory
import javax.swing.DefaultListCellRenderer
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingConstants

class CiEvidencePanel(
    private val project: Project,
    private val exportProjectEvidence: () -> Unit,
    private val findProjectEntries: (String) -> List<RequirementsScanner.CodeElementInfo> = { emptyList() }
) : Disposable {
    private val currentPathField = JTextField()
    private val baselinePathField = JTextField()
    private val chooseCurrentButton = JButton("Choose…")
    private val chooseBaselineButton = JButton("Choose…")
    private val clearBaselineButton = JButton("Clear")
    private val verifyButton = JButton("Run local verification")
    private val exportButton = JButton("Export project evidence…")
    private val copyCommandButton = JButton("Copy Gradle command")
    private val openWorkflowButton = JButton("Open .github/workflows/ci.yml")
    private val artifactComboBox = JComboBox<TraceEvidenceArtifact>()
    private val openSourceButton = JButton("Open selected source")
    private val openRequirementLinkButton = JButton("Open requirement link")
    private val statusLabel = JLabel("Ready")
    private val outputArea = JTextArea().apply {
        isEditable = false
        lineWrap = true
        wrapStyleWord = true
        font = Font(Font.MONOSPACED, Font.PLAIN, font.size)
        text = "Select a current evidence JSON report, optionally select a baseline, then run the local gate preview."
    }
    private val root = JPanel(BorderLayout(8, 8))
    private val generation = AtomicLong()
    @Volatile private var disposed = false
    private var projectScanInProgress = true
    private var verificationInProgress = false
    private var verificationFuture: Future<*>? = null
    private var verifiedResult: TraceEvidenceVerificationResult? = null

    val component: JComponent
        get() = root

    init {
        root.border = JBUI.Borders.empty(10)
        root.add(createSelectorPanel(), BorderLayout.NORTH)
        root.add(JScrollPane(outputArea), BorderLayout.CENTER)
        installActions()
        refreshEnabledState()
    }

    fun setProjectScanInProgress(inProgress: Boolean) {
        projectScanInProgress = inProgress
        if (inProgress) {
            clearArtifactNavigation()
        }
        refreshEnabledState()
    }

    private fun createSelectorPanel(): JPanel {
        val panel = JPanel(GridBagLayout())
        val constraints = GridBagConstraints().apply {
            insets = Insets(3, 3, 3, 3)
            fill = GridBagConstraints.HORIZONTAL
            weightx = 1.0
        }
        addRow(panel, constraints, 0, "Current JSON report", currentPathField, chooseCurrentButton)
        addRow(
            panel,
            constraints,
            1,
            "Optional baseline JSON",
            baselinePathField,
            chooseBaselineButton,
            clearBaselineButton
        )

        constraints.gridx = 0
        constraints.gridy = 2
        constraints.gridwidth = 4
        constraints.weightx = 1.0
        panel.add(JLabel(
            "<html><b>Local gate preview.</b> The bundled TraceEvidenceVerifier reads only the selected local files; " +
                "this tab does not poll GitHub Actions, use network access, or collect credentials.</html>"
        ), constraints)

        val actions = JPanel(FlowLayout(FlowLayout.LEFT, 6, 0)).apply {
            add(verifyButton)
            add(exportButton)
            add(copyCommandButton)
            add(openWorkflowButton)
        }
        constraints.gridy = 3
        panel.add(actions, constraints)

        constraints.gridy = 4
        constraints.gridwidth = 4
        panel.add(createArtifactNavigationPanel(), constraints)

        constraints.gridy = 5
        statusLabel.horizontalAlignment = SwingConstants.LEFT
        panel.add(statusLabel, constraints)
        panel.border = BorderFactory.createEmptyBorder(0, 0, 6, 0)
        return panel
    }

    private fun createArtifactNavigationPanel(): JPanel {
        artifactComboBox.accessibleContext.accessibleName = "Verified report artifact"
        artifactComboBox.renderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(
                list: JList<*>?,
                value: Any?,
                index: Int,
                isSelected: Boolean,
                cellHasFocus: Boolean
            ): Component {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                if (value is TraceEvidenceArtifact) {
                    val displayName = value.displayName.ifBlank { value.stableId }
                    text = buildString {
                        append(displayName)
                        if (value.requirementIds.isNotEmpty()) {
                            append(" — ")
                            append(value.requirementIds.joinToString(", "))
                        }
                    }
                    toolTipText = value.stableId
                }
                return this
            }
        }
        return JPanel(FlowLayout(FlowLayout.LEFT, 6, 0)).apply {
            add(JLabel("Verified artifact"))
            add(artifactComboBox)
            add(openSourceButton)
            add(openRequirementLinkButton)
        }
    }

    private fun addRow(
        panel: JPanel,
        constraints: GridBagConstraints,
        row: Int,
        label: String,
        field: JTextField,
        vararg buttons: JButton
    ) {
        constraints.gridy = row
        constraints.gridwidth = 1
        constraints.weightx = 0.0
        constraints.gridx = 0
        panel.add(JLabel(label), constraints)

        constraints.gridx = 1
        constraints.weightx = 1.0
        field.columns = 40
        field.accessibleContext.accessibleName = label
        panel.add(field, constraints)

        buttons.forEachIndexed { index, button ->
            constraints.gridx = 2 + index
            constraints.weightx = 0.0
            panel.add(button, constraints)
        }
    }

    private fun installActions() {
        chooseCurrentButton.addActionListener { chooseJson("Choose Current Evidence Report", currentPathField) }
        chooseBaselineButton.addActionListener { chooseJson("Choose Baseline Evidence Report", baselinePathField) }
        clearBaselineButton.addActionListener {
            baselinePathField.text = ""
            statusLabel.text = "Baseline cleared"
            refreshEnabledState()
        }
        verifyButton.addActionListener { runVerification() }
        exportButton.addActionListener { exportProjectEvidence() }
        copyCommandButton.addActionListener { copyGradleCommand() }
        openWorkflowButton.addActionListener { openWorkflow() }
        openSourceButton.addActionListener { openSelectedSource() }
        openRequirementLinkButton.addActionListener { openSelectedRequirementLink() }
        artifactComboBox.addActionListener { refreshEnabledState() }
        installReportPathChangeListener(currentPathField)
        installReportPathChangeListener(baselinePathField)
    }

    private fun installReportPathChangeListener(field: JTextField) {
        field.document.addDocumentListener(object : javax.swing.event.DocumentListener {
            override fun insertUpdate(event: javax.swing.event.DocumentEvent) = clearStaleReport()
            override fun removeUpdate(event: javax.swing.event.DocumentEvent) = clearStaleReport()
            override fun changedUpdate(event: javax.swing.event.DocumentEvent) = clearStaleReport()

            private fun clearStaleReport() {
                if (verifiedResult != null || artifactComboBox.itemCount > 0) {
                    clearArtifactNavigation()
                    statusLabel.text = "Report selection changed — verify again"
                    refreshEnabledState()
                }
            }
        })
    }

    private fun chooseJson(title: String, destination: JTextField) {
        val descriptor = FileChooserDescriptor(true, false, false, false, false, false).apply {
            this.title = title
            description = "Choose a version 1 requirements traceability evidence report"
            withExtensionFilter("JSON", "json")
        }
        val selected = FileChooser.chooseFile(descriptor, project, suggestedFile(destination.text))
        if (selected != null) {
            destination.text = selected.path
            statusLabel.text = "Ready"
            clearArtifactNavigation()
            refreshEnabledState()
        }
    }

    private fun suggestedFile(value: String): VirtualFile? {
        if (value.isBlank()) return projectVirtualRoot()
        val path = try {
            Path.of(value)
        } catch (_: InvalidPathException) {
            return projectVirtualRoot()
        }
        return LocalFileSystem.getInstance().findFileByNioFile(path)
            ?: path.parent?.let(LocalFileSystem.getInstance()::findFileByNioFile)
            ?: projectVirtualRoot()
    }

    private fun runVerification() {
        if (disposed || verificationInProgress || projectScanInProgress) return
        val current = currentPathField.text.trim()
        val baseline = baselinePathField.text.trim().ifBlank { null }
        if (current.isEmpty()) {
            showFailure("Choose or enter a current evidence JSON report.", "", baseline)
            return
        }

        val runId = generation.incrementAndGet()
        clearArtifactNavigation()
        verificationInProgress = true
        statusLabel.text = "Verifying locally…"
        outputArea.text = "Running TraceEvidenceVerifier on a background worker…"
        refreshEnabledState()

        verificationFuture = AppExecutorUtil.getAppExecutorService().submit {
            val result = try {
                CiEvidenceLogic.verify(current, baseline)
            } catch (exception: Exception) {
                CiEvidenceLogic.failureResult(
                    current,
                    baseline,
                    "Local verification failed: ${exception.message ?: exception.javaClass.simpleName}"
                )
            } catch (error: LinkageError) {
                CiEvidenceLogic.failureResult(
                    current,
                    baseline,
                    "Trace verifier runtime is unavailable: ${error.message ?: error.javaClass.simpleName}"
                )
            }
            ApplicationManager.getApplication().invokeLater(
                {
                    if (!disposed && generation.get() == runId) {
                        publishResult(result)
                    }
                },
                ModalityState.any()
            )
        }
    }

    private fun publishResult(result: TraceEvidenceVerificationResult) {
        verificationInProgress = false
        verificationFuture = null
        statusLabel.text = CiEvidenceLogic.present(result).lineSequence().take(2)
            .joinToString("  •  ")
        outputArea.text = CiEvidenceLogic.present(result)
        outputArea.caretPosition = 0
        val report = result.report
        if (
            !projectScanInProgress &&
            report != null &&
            result.exitCode in setOf(TraceEvidenceExitCode.SUCCESS, TraceEvidenceExitCode.POLICY_GAPS)
        ) {
            verifiedResult = result
            report.artifacts.sortedBy { it.stableId }.forEach(artifactComboBox::addItem)
            if (artifactComboBox.itemCount > 0) {
                artifactComboBox.selectedIndex = 0
            }
        } else {
            clearArtifactNavigation()
        }
        refreshEnabledState()
    }

    private fun openSelectedSource() {
        if (disposed || projectScanInProgress || verificationInProgress) return
        val artifact = selectedArtifact() ?: return
        val location = when (val parsed = CiEvidenceNavigation.parseStableId(artifact.stableId)) {
            is ArtifactStableId.RustMarker -> parsed
            is ArtifactStableId.CppMarker -> parsed
            is ArtifactStableId.ProjectSymbol -> return openProjectSymbol(parsed.stableId)
            is ArtifactStableId.Unsupported -> return showNavigationWarning(parsed.message)
            is ArtifactStableId.Malformed -> return showNavigationWarning(parsed.message)
        }
        if (reportIsFromDifferentRepository()) {
            return showNavigationWarning(
                "This report is from another repository. Open the matching project before opening source."
            )
        }

        val root = projectVirtualRoot()
            ?: return showNavigationWarning("The current project root is unavailable.")
        val file = root.findFileByRelativePath(location.relativePath)
            ?: return showNavigationWarning(
                "Source file '${location.relativePath}' is missing beneath the current project root. " +
                    "The selected report may belong to another repository."
            )
        if (!file.isValid || file.isDirectory || !VfsUtilCore.isAncestor(root, file, true)) {
            return showNavigationWarning(
                "Resolved source location '${location.relativePath}' is not a file beneath this project root."
            )
        }
        val containedPath = try {
            val rootPath = root.toNioPath()
            val expectedPath = CiEvidenceNavigation.resolveContainedPath(rootPath, location.relativePath)
            val filePath = file.toNioPath()
            if (expectedPath == null || !Files.isSameFile(expectedPath, filePath)) {
                null
            } else {
                val rootRealPath = rootPath.toRealPath()
                filePath.toRealPath().takeIf { it.startsWith(rootRealPath) }
            }
        } catch (_: Exception) {
            null
        }
        if (containedPath == null) {
            return showNavigationWarning("Source location was rejected because it escapes the project root.")
        }

        val document = FileDocumentManager.getInstance().getDocument(file)
            ?: return showNavigationWarning("Source file '${location.relativePath}' cannot be opened as text.")
        if (!CiEvidenceNavigation.isSourceLineInRange(location.line, document.lineCount)) {
            return showNavigationWarning(
                "Source line ${location.line} is out of range for '${location.relativePath}' " +
                    "(${document.lineCount} lines)."
            )
        }

        val editor = FileEditorManager.getInstance(project).openTextEditor(
            OpenFileDescriptor(project, file, location.line - 1, 0),
            true
        )
        if (editor == null) {
            showNavigationWarning("Source file '${location.relativePath}' could not be opened.")
        } else {
            statusLabel.text = "Opened ${location.relativePath}:${location.line}"
        }
    }

    private fun openProjectSymbol(stableId: String) {
        if (reportIsFromDifferentRepository()) {
            showNavigationWarning(
                "This report is from another repository. Open the matching project before opening source."
            )
            return
        }
        val matches = findProjectEntries(stableId)
        if (matches.isEmpty()) {
            return showNavigationWarning(
                "Source symbol '$stableId' is not in the current project scan. " +
                    "Enable the matching scan scope and refresh, then retry."
            )
        }
        if (matches.size > 1) {
            return showNavigationWarning(
                "Source symbol '$stableId' is ambiguous across the languages in the current project. " +
                    "Open the matching source from the Trace Workspace instead."
            )
        }
        val entry = matches.single()
        val file = entry.virtualFile?.takeIf { it.isValid && !it.isDirectory }
            ?: return showNavigationWarning("The scanned source file for '$stableId' is unavailable.")
        val range = ApplicationManager.getApplication().runReadAction(
            Computable { RequirementsScanner.liveNavigationRange(entry) }
        )
            ?: return showNavigationWarning("The scanned source element for '$stableId' no longer exists.")
        val document = FileDocumentManager.getInstance().getDocument(file)
            ?: return showNavigationWarning("Source file '${file.name}' cannot be opened as text.")
        val offset = range.startOffset.coerceIn(0, document.textLength)
        val editor = FileEditorManager.getInstance(project).openTextEditor(
            OpenFileDescriptor(project, file, offset),
            true
        )
        if (editor == null) {
            showNavigationWarning("Source file '${file.name}' could not be opened.")
        } else {
            statusLabel.text = "Opened ${entry.elementName}"
        }
    }

    private fun openSelectedRequirementLink() {
        if (disposed || projectScanInProgress || verificationInProgress) return
        val links = CiEvidenceNavigation.safeExternalLinks(
            selectedArtifact()?.externalLinks.orEmpty()
        )
        when {
            links.isEmpty() -> showNavigationWarning(
                "The selected artifact has no safe HTTP(S) external requirement link."
            )
            links.size == 1 -> BrowserUtil.browse(links.single())
            else -> JBPopupFactory.getInstance()
                .createPopupChooserBuilder(links)
                .setTitle("Select Requirement Link")
                .setItemChosenCallback(BrowserUtil::browse)
                .createPopup()
                .showUnderneathOf(openRequirementLinkButton)
        }
    }

    private fun selectedArtifact(): TraceEvidenceArtifact? =
        artifactComboBox.selectedItem as? TraceEvidenceArtifact

    private fun reportIsFromDifferentRepository(): Boolean {
        val result = verifiedResult ?: return true
        val reportPath = try {
            Path.of(result.currentPath).toAbsolutePath().normalize()
        } catch (_: Exception) {
            return true
        }
        val projectPath = try {
            Path.of(project.basePath ?: return true).toAbsolutePath().normalize()
        } catch (_: Exception) {
            return true
        }
        val projectRepository = findRepositoryRoot(projectPath)
        val reportRepository = findRepositoryRoot(reportPath.parent ?: reportPath)
        if (projectRepository == null || reportRepository == null) {
            return false
        }
        return try {
            !Files.isSameFile(projectRepository, reportRepository)
        } catch (_: Exception) {
            projectRepository != reportRepository
        }
    }

    private fun findRepositoryRoot(start: Path): Path? {
        var candidate: Path? = start
        while (candidate != null) {
            if (Files.exists(candidate.resolve(".git"))) {
                return candidate
            }
            candidate = candidate.parent
        }
        return null
    }

    private fun showNavigationWarning(message: String) {
        statusLabel.text = message
        Messages.showWarningDialog(project, message, "Report Navigation")
    }

    private fun copyGradleCommand() {
        val current = currentPathField.text.trim()
        if (current.isEmpty()) {
            showFailure("A current report path is required to render the Gradle command.", "", null)
            return
        }
        val missing = missingGradleIntegrationFiles()
        if (missing.isNotEmpty()) {
            showFailure(
                "Cannot use the project Gradle gate: missing ${missing.joinToString(", ")}.",
                current,
                baselinePathField.text.trim().ifBlank { null }
            )
            return
        }
        try {
            val command = CiEvidenceLogic.renderGradleCommand(
                current,
                baselinePathField.text.trim().ifBlank { null },
                SystemInfo.isWindows
            )
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(command), null)
            statusLabel.text = "Gradle command copied"
            outputArea.text = command
        } catch (exception: IllegalArgumentException) {
            showFailure(
                exception.message ?: "The selected path cannot be safely rendered as a command.",
                current,
                baselinePathField.text.trim().ifBlank { null }
            )
        }
    }

    private fun openWorkflow() {
        val file = projectWorkflowFile()
        if (file == null || !file.isValid) {
            showFailure(
                "The workflow file .github/workflows/ci.yml is missing from this project.",
                currentPathField.text.trim(),
                baselinePathField.text.trim().ifBlank { null }
            )
            return
        }
        FileEditorManager.getInstance(project).openTextEditor(
            OpenFileDescriptor(project, file),
            true
        )
        statusLabel.text = "Opened local .github/workflows/ci.yml"
    }

    private fun projectWorkflowFile(): VirtualFile? =
        projectVirtualRoot()?.findFileByRelativePath(".github/workflows/ci.yml")

    private fun missingGradleIntegrationFiles(): List<String> {
        val root = projectVirtualRoot() ?: return listOf("project root")
        return listOfNotNull(
            if (root.findChild(if (SystemInfo.isWindows) "gradlew.bat" else "gradlew") == null) {
                if (SystemInfo.isWindows) "gradlew.bat" else "gradlew"
            } else {
                null
            },
            if (root.findFileByRelativePath("trace-evidence-verifier/build.gradle.kts") == null) {
                "trace-evidence-verifier/build.gradle.kts"
            } else {
                null
            },
            if (root.findFileByRelativePath(
                    "trace-evidence-verifier/src/main/kotlin/com/qvlx/traceevidence/TraceEvidenceVerifier.kt"
                ) == null
            ) {
                "TraceEvidenceVerifier.kt"
            } else {
                null
            }
        )
    }

    private fun projectVirtualRoot(): VirtualFile? {
        val basePath = project.basePath ?: return null
        return try {
            LocalFileSystem.getInstance().findFileByPath(basePath)
        } catch (_: InvalidPathException) {
            null
        }
    }

    private fun showFailure(
        message: String,
        current: String,
        baseline: String?
    ) {
        clearArtifactNavigation()
        val result = CiEvidenceLogic.failureResult(current, baseline, message)
        statusLabel.text = "Format error  •  Exit code: ${result.exitCode.code}"
        outputArea.text = CiEvidenceLogic.present(result)
    }

    private fun clearArtifactNavigation() {
        verifiedResult = null
        artifactComboBox.removeAllItems()
        artifactComboBox.selectedIndex = -1
    }

    private fun refreshEnabledState() {
        if (disposed) return
        val busy = verificationInProgress || projectScanInProgress
        currentPathField.isEnabled = !busy
        baselinePathField.isEnabled = !busy
        chooseCurrentButton.isEnabled = !busy
        chooseBaselineButton.isEnabled = !busy
        clearBaselineButton.isEnabled = !busy && baselinePathField.text.isNotEmpty()
        verifyButton.isEnabled = !busy
        exportButton.isEnabled = !busy
        copyCommandButton.isEnabled = !verificationInProgress
        openWorkflowButton.isEnabled = !verificationInProgress
        val artifact = selectedArtifact()
        artifactComboBox.isEnabled = !busy && artifactComboBox.itemCount > 0
        openSourceButton.isEnabled = !busy && artifact != null
        openRequirementLinkButton.isEnabled = !busy &&
            CiEvidenceNavigation.safeExternalLinks(artifact?.externalLinks.orEmpty()).isNotEmpty()
    }

    override fun dispose() {
        disposed = true
        generation.incrementAndGet()
        verificationFuture?.cancel(true)
        verificationFuture = null
        listOf(
            chooseCurrentButton,
            chooseBaselineButton,
            clearBaselineButton,
            verifyButton,
            exportButton,
            copyCommandButton,
            openWorkflowButton,
            openSourceButton,
            openRequirementLinkButton
        ).forEach { it.isEnabled = false }
        artifactComboBox.isEnabled = false
        clearArtifactNavigation()
    }
}
