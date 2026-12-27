import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.HexFormat

plugins {
    id("java")
    id("jacoco")
    id("org.jetbrains.kotlin.jvm") version "2.1.0"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "com.qvlx"
version = providers.gradleProperty("pluginVersion").get()

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

val traceEvidenceVerifierRuntime by configurations.registering {
    isCanBeConsumed = false
    isCanBeResolved = true
}

// Configure IntelliJ Platform Gradle Plugin
// Read more: https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
dependencies {
    implementation(project(":annotations"))
    implementation(project(":trace-evidence-verifier"))
    intellijPlatform {
        create("IC", "2025.1.4.1")
        testFramework(org.jetbrains.intellij.platform.gradle.TestFrameworkType.Platform)

        // Add necessary plugin dependencies for compilation here, example:
        bundledPlugin("com.intellij.java")
    }
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testImplementation("junit:junit:4.13.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    add("traceEvidenceVerifierRuntime", project(":trace-evidence-verifier"))
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

intellijPlatform {
    pluginConfiguration {
        ideaVersion {
            sinceBuild = "251"
        }
        vendor {
            name = "QVLX LLC"
        }

        changeNotes = """
            Bidirectional trace matrix, policy-driven review queue, baseline drift detection,
            richer audit-safe CSV exports, safer scan lifecycle, keyboard navigation, and
            regression-tested framework classification filtering.
        """.trimIndent()
    }

    pluginVerification {
        ides {
            ide("IC", "2025.1.4.1")
        }
    }
}

tasks {
    // Set the JVM compatibility versions
    withType<JavaCompile> {
        sourceCompatibility = "21"
        targetCompatibility = "21"
        options.release.set(21)
    }

    test {
        useJUnitPlatform()
    }

    processResources {
        from(listOf(rootProject.file("LICENSE"), rootProject.file("NOTICE"))) {
            into("META-INF")
        }
    }

    register<JavaExec>("verifyTraceEvidence") {
        group = "verification"
        description = "Validates and optionally diffs portable trace evidence JSON reports."
        dependsOn(":trace-evidence-verifier:classes")
        classpath = traceEvidenceVerifierRuntime.get()
        mainClass.set("com.qvlx.traceevidence.TraceEvidenceVerifyCliKt")

        val currentEvidence = providers.gradleProperty("traceEvidence")
        val baselineEvidence = providers.gradleProperty("traceBaselineEvidence")
        val failOnDrift = providers.gradleProperty("traceEvidenceFailOnDrift").orElse("false")
        val failOnFormat = providers.gradleProperty("traceEvidenceFailOnFormat").orElse("true")
        val failOnPolicy = providers.gradleProperty("traceEvidenceFailOnPolicy").orElse("true")
        inputs.property("traceEvidence", currentEvidence).optional(true)
        inputs.property("traceBaselineEvidence", baselineEvidence).optional(true)
        inputs.property("traceEvidenceFailOnDrift", failOnDrift)
        inputs.property("traceEvidenceFailOnFormat", failOnFormat)
        inputs.property("traceEvidenceFailOnPolicy", failOnPolicy)
        argumentProviders.add(org.gradle.process.CommandLineArgumentProvider {
            val current = currentEvidence.orNull
                ?: throw GradleException(
                    "Required property -PtraceEvidence=<current-report.json> is missing"
                )
            listOf(
                "--fail-on-drift=${failOnDrift.get()}",
                "--fail-on-format=${failOnFormat.get()}",
                "--fail-on-policy=${failOnPolicy.get()}"
            ) + current + listOfNotNull(baselineEvidence.orNull)
        })
    }

    jacocoTestReport {
        dependsOn(test)
        reports {
            xml.required.set(true)
            html.required.set(true)
            csv.required.set(false)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

val smokeFixtureReport = layout.buildDirectory.file("evidence/fixture-report.json")
val verifierTranscript = layout.buildDirectory.file("evidence/verifier-transcript.txt")
val evidenceManifest = layout.buildDirectory.file("evidence/evidence-manifest.json")

val generateTraceEvidenceFixture by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Generates a clean report through the production JSON export path."
    notCompatibleWithConfigurationCache("Build-script fixture arguments are resolved from a layout provider.")
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.qvlx.requirements.TraceEvidenceSmokeFixture")
    outputs.file(smokeFixtureReport)
    argumentProviders.add(org.gradle.process.CommandLineArgumentProvider {
        listOf(smokeFixtureReport.get().asFile.absolutePath)
    })
}

val verifyTraceEvidenceSmoke by tasks.registering(JavaExec::class) {
    group = "verification"
    description = "Runs the verifier distribution entry point against an exported fixture."
    notCompatibleWithConfigurationCache("The verifier transcript output stream is configured at execution time.")
    dependsOn(generateTraceEvidenceFixture, ":trace-evidence-verifier:classes")
    classpath = traceEvidenceVerifierRuntime.get()
    mainClass.set("com.qvlx.traceevidence.TraceEvidenceVerifyCliKt")
    inputs.file(smokeFixtureReport)
    outputs.file(verifierTranscript)
    argumentProviders.add(org.gradle.process.CommandLineArgumentProvider {
        listOf(
            "--fail-on-drift=false",
            "--fail-on-format=true",
            "--fail-on-policy=true",
            smokeFixtureReport.get().asFile.absolutePath
        )
    })
    doFirst {
        val transcript = verifierTranscript.get().asFile
        transcript.parentFile.mkdirs()
        standardOutput = FileOutputStream(transcript)
    }
    doLast {
        (standardOutput as? Closeable)?.close()
    }
}

val sourceRepository = providers.environmentVariable("GITHUB_REPOSITORY")
    .orElse(providers.gradleProperty("traceEvidenceSourceRepository"))
    .orElse("")
val sourceRef = providers.environmentVariable("GITHUB_REF")
    .orElse(providers.gradleProperty("traceEvidenceSourceRef"))
    .orElse("")
val sourceSha = providers.environmentVariable("GITHUB_SHA")
    .orElse(providers.gradleProperty("traceEvidenceSourceSha"))
    .orElse("")
val workflow = providers.environmentVariable("GITHUB_WORKFLOW").orElse("")
val workflowRunId = providers.environmentVariable("GITHUB_RUN_ID").orElse("")
val workflowRunAttempt = providers.environmentVariable("GITHUB_RUN_ATTEMPT").orElse("")
val workflowEvent = providers.environmentVariable("GITHUB_EVENT_NAME").orElse("")
val workflowActor = providers.environmentVariable("GITHUB_ACTOR").orElse("")
val runnerOs = providers.environmentVariable("RUNNER_OS").orElse("")
val runnerArch = providers.environmentVariable("RUNNER_ARCH").orElse("")
val gradleVersion = gradle.gradleVersion

val generateEvidenceManifest by tasks.registering {
    group = "verification"
    description = "Creates an unsigned manifest binding CI provenance to the fixture and verifier transcript."
    notCompatibleWithConfigurationCache("The manifest action computes runtime provenance and artifact digests.")
    dependsOn(verifyTraceEvidenceSmoke)
    inputs.file(smokeFixtureReport)
    inputs.file(verifierTranscript)
    outputs.file(evidenceManifest)
    doLast {
        fun json(value: String): String = buildString {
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
        fun sha256(file: File): String {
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

        val fixture = smokeFixtureReport.get().asFile
        val transcript = verifierTranscript.get().asFile
        val output = evidenceManifest.get().asFile
        output.parentFile.mkdirs()
        output.writeText(
            buildString {
                appendLine("{")
                appendLine("  \"schemaVersion\": 1,")
                appendLine("  \"manifestType\": \"requirements-traceability-ci-evidence\",")
                appendLine("  \"generatedAtUtc\": ${json(Instant.now().toString())},")
                appendLine("  \"provenance\": {")
                appendLine("    \"repository\": ${json(sourceRepository.get())},")
                appendLine("    \"sourceRef\": ${json(sourceRef.get())},")
                appendLine("    \"sourceSha\": ${json(sourceSha.get())},")
                appendLine("    \"workflow\": ${json(workflow.get())},")
                appendLine("    \"workflowRunId\": ${json(workflowRunId.get())},")
                appendLine("    \"workflowRunAttempt\": ${json(workflowRunAttempt.get())},")
                appendLine("    \"eventName\": ${json(workflowEvent.get())},")
                appendLine("    \"actor\": ${json(workflowActor.get())},")
                appendLine("    \"runnerOs\": ${json(runnerOs.get())},")
                appendLine("    \"runnerArch\": ${json(runnerArch.get())},")
                appendLine("    \"javaVersion\": ${json(System.getProperty("java.version"))},")
                appendLine("    \"gradleVersion\": ${json(gradleVersion)}")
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
}

val packageVerificationEvidence by tasks.registering(Zip::class) {
    group = "verification"
    description = "Packages tests, coverage, plugin verification, and verifier evidence."
    dependsOn(
        "test",
        "jacocoTestReport",
        "verifyPlugin",
        ":annotations:test",
        ":trace-evidence-verifier:test",
        ":trace-evidence-verifier:jacocoTestReport",
        ":trace-evidence-verifier:distZip",
        generateEvidenceManifest
    )
    archiveFileName.set("requirements-traceability-verification-evidence-${project.version}.zip")
    destinationDirectory.set(layout.buildDirectory.dir("release-evidence"))
    from("build/test-results") {
        into("test-results/root")
        include("**/*.xml")
    }
    from("annotations/build/test-results") {
        into("test-results/annotations")
        include("**/*.xml")
    }
    from("trace-evidence-verifier/build/test-results") {
        into("test-results/verifier")
        include("**/*.xml")
    }
    from("build/reports/jacoco") {
        into("coverage/root")
    }
    from("trace-evidence-verifier/build/reports/jacoco") {
        into("coverage/verifier")
    }
    from("build/reports/pluginVerifier") {
        into("plugin-verifier")
    }
    from(layout.buildDirectory.dir("evidence")) {
        into("evidence")
    }
}
