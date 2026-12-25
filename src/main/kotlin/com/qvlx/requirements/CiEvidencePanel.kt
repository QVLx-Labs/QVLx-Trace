package com.qvlx.requirements

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.concurrency.AppExecutorUtil
import com.intellij.util.ui.JBUI
import com.qvlx.traceevidence.TraceEvidenceVerificationResult
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.Insets
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JTextArea
import javax.swing.JTextField
import javax.swing.SwingConstants

class CiEvidencePanel(
    private val project: Project,
    private val exportProjectEvidence: () -> Unit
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
        statusLabel.horizontalAlignment = SwingConstants.LEFT
        panel.add(statusLabel, constraints)
        panel.border = BorderFactory.createEmptyBorder(0, 0, 6, 0)
        return panel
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
        refreshEnabledState()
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
        val result = CiEvidenceLogic.failureResult(current, baseline, message)
        statusLabel.text = "Format error  •  Exit code: ${result.exitCode.code}"
        outputArea.text = CiEvidenceLogic.present(result)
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
            openWorkflowButton
        ).forEach { it.isEnabled = false }
    }
}
