package com.qvlx.build

import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

abstract class RunEvidenceJavaTask @Inject constructor(
    private val execOperations: ExecOperations
) : DefaultTask() {
    @get:InputFiles
    @get:Classpath
    abstract val runtimeClasspath: ConfigurableFileCollection

    @get:Input
    abstract val mainClassName: Property<String>

    @get:Input
    abstract val arguments: ListProperty<String>

    @get:Input
    abstract val captureOutput: Property<Boolean>

    @get:OutputFile
    abstract val outputFile: RegularFileProperty

    init {
        captureOutput.convention(false)
    }

    @TaskAction
    fun run() {
        val output = outputFile.get().asFile
        output.parentFile.mkdirs()
        if (captureOutput.get()) {
            output.outputStream().buffered().use { stream ->
                execOperations.javaexec {
                    classpath = runtimeClasspath
                    mainClass.set(mainClassName.get())
                    args(arguments.get())
                    standardOutput = stream
                    errorOutput = stream
                }.rethrowFailure()
            }
        } else {
            execOperations.javaexec {
                classpath = runtimeClasspath
                mainClass.set(mainClassName.get())
                args(arguments.get())
            }.rethrowFailure()
        }
    }
}

abstract class GenerateEvidenceManifestTask : DefaultTask() {
    @get:InputFile
    abstract val fixtureReport: RegularFileProperty

    @get:InputFile
    abstract val verifierTranscript: RegularFileProperty

    @get:OutputFile
    abstract val manifest: RegularFileProperty

    @get:Input
    abstract val repository: Property<String>

    @get:Input
    abstract val sourceRef: Property<String>

    @get:Input
    abstract val sourceSha: Property<String>

    @get:Input
    abstract val workflow: Property<String>

    @get:Input
    abstract val workflowRunId: Property<String>

    @get:Input
    abstract val workflowRunAttempt: Property<String>

    @get:Input
    abstract val eventName: Property<String>

    @get:Input
    abstract val actor: Property<String>

    @get:Input
    abstract val runnerOs: Property<String>

    @get:Input
    abstract val runnerArch: Property<String>

    @get:Input
    abstract val javaVersion: Property<String>

    @get:Input
    abstract val gradleVersion: Property<String>

    @TaskAction
    fun generate() {
        val fixture = fixtureReport.get().asFile
        val transcript = verifierTranscript.get().asFile
        val output = manifest.get().asFile
        output.parentFile.mkdirs()
        output.writeText(
            buildString {
                appendLine("{")
                appendLine("  \"schemaVersion\": 1,")
                appendLine("  \"manifestType\": \"qvlx-trace-ci-evidence\",")
                appendLine("  \"generatedAtUtc\": ${json(Instant.now().toString())},")
                appendLine("  \"provenance\": {")
                appendLine("    \"repository\": ${json(repository.get())},")
                appendLine("    \"sourceRef\": ${json(sourceRef.get())},")
                appendLine("    \"sourceSha\": ${json(sourceSha.get())},")
                appendLine("    \"workflow\": ${json(workflow.get())},")
                appendLine("    \"workflowRunId\": ${json(workflowRunId.get())},")
                appendLine("    \"workflowRunAttempt\": ${json(workflowRunAttempt.get())},")
                appendLine("    \"eventName\": ${json(eventName.get())},")
                appendLine("    \"actor\": ${json(actor.get())},")
                appendLine("    \"runnerOs\": ${json(runnerOs.get())},")
                appendLine("    \"runnerArch\": ${json(runnerArch.get())},")
                appendLine("    \"javaVersion\": ${json(javaVersion.get())},")
                appendLine("    \"gradleVersion\": ${json(gradleVersion.get())}")
                appendLine("  },")
                appendLine("  \"artifacts\": [")
                appendLine("    {")
                appendLine("      \"kind\": \"exported-fixture-report\",")
                appendLine("      \"path\": \"fixture-report.json\",")
                appendLine("      \"sha256\": ${json(sha256(fixture))},")
                appendLine("      \"bytes\": ${fixture.length()}")
                appendLine("    },")
                appendLine("    {")
                appendLine("      \"kind\": \"verifier-transcript\",")
                appendLine("      \"path\": \"verifier-transcript.txt\",")
                appendLine("      \"sha256\": ${json(sha256(transcript))},")
                appendLine("      \"bytes\": ${transcript.length()}")
                appendLine("    }")
                appendLine("  ]")
                appendLine("}")
            }
        )
    }

    private fun json(value: String): String = buildString {
        append('"')
        value.forEach { character ->
            when (character) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (character.code < 0x20) {
                    append("\\u")
                    append(character.code.toString(16).padStart(4, '0'))
                } else {
                    append(character)
                }
            }
        }
        append('"')
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var read = stream.read(buffer)
            while (read >= 0) {
                digest.update(buffer, 0, read)
                read = stream.read(buffer)
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }
}
