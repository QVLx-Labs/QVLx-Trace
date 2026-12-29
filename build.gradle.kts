import com.qvlx.build.GenerateEvidenceManifestTask
import com.qvlx.build.RunEvidenceJavaTask
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType

plugins {
    id("java")
    id("jacoco")
    id("org.jetbrains.kotlin.jvm") version "2.1.0"
    id("org.jetbrains.intellij.platform") version "2.7.1"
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
            CLion Nova support: dependency-free C/C++ documentation markers for functions,
            methods, types, and variables, with gutter coverage, marker inspection, quick
            fixes, source navigation, and QVLx trace reports. Java and language-specific
            support remain optional so the plugin installs in each supported IDE.
        """.trimIndent()
    }

    pluginVerification {
        ides {
            create("IC", "2025.1.4.1")
            create(IntelliJPlatformType.RustRover, providers.gradleProperty("rustRoverVersion"))
            create(IntelliJPlatformType.CLion, providers.gradleProperty("clionVersion"))
        }
        ignoredProblemsFile = layout.projectDirectory.file("gradle/plugin-verifier-ignored-problems.txt")
    }
}

intellijPlatformTesting {
    runIde {
        register("runRustRover") {
            val localRustRover = providers.gradleProperty("rustRoverPath")
            if (localRustRover.isPresent) {
                localPath = file(localRustRover.get())
            } else {
                type = IntelliJPlatformType.RustRover
                version = providers.gradleProperty("rustRoverVersion")
            }
        }
        register("runCLion") {
            val localCLion = providers.gradleProperty("clionPath")
            if (localCLion.isPresent) {
                localPath = file(localCLion.get())
            } else {
                type = IntelliJPlatformType.CLion
                version = providers.gradleProperty("clionVersion")
            }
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

val generateTraceEvidenceFixture by tasks.registering(RunEvidenceJavaTask::class) {
    group = "verification"
    description = "Generates a clean report through the production JSON export path."
    dependsOn("testClasses")
    runtimeClasspath.from(sourceSets["test"].runtimeClasspath)
    mainClassName.set("com.qvlx.requirements.TraceEvidenceSmokeFixture")
    arguments.add(smokeFixtureReport.map { it.asFile.absolutePath })
    outputFile.set(smokeFixtureReport)
}

val verifyTraceEvidenceSmoke by tasks.registering(RunEvidenceJavaTask::class) {
    group = "verification"
    description = "Runs the verifier distribution entry point against an exported fixture."
    dependsOn(generateTraceEvidenceFixture, ":trace-evidence-verifier:classes")
    runtimeClasspath.from(traceEvidenceVerifierRuntime)
    mainClassName.set("com.qvlx.traceevidence.TraceEvidenceVerifyCliKt")
    captureOutput.set(true)
    arguments.add("--fail-on-drift=false")
    arguments.add("--fail-on-format=true")
    arguments.add("--fail-on-policy=true")
    arguments.add(smokeFixtureReport.map { it.asFile.absolutePath })
    inputs.file(smokeFixtureReport)
    outputFile.set(verifierTranscript)
}

val sourceRepository = providers.environmentVariable("GITHUB_REPOSITORY")
    .orElse(providers.gradleProperty("traceEvidenceSourceRepository"))
    .orElse("")
val evidenceSourceRef = providers.environmentVariable("GITHUB_REF")
    .orElse(providers.gradleProperty("traceEvidenceSourceRef"))
    .orElse("")
val evidenceSourceSha = providers.environmentVariable("GITHUB_SHA")
    .orElse(providers.gradleProperty("traceEvidenceSourceSha"))
    .orElse("")
val evidenceWorkflow = providers.environmentVariable("GITHUB_WORKFLOW").orElse("")
val evidenceWorkflowRunId = providers.environmentVariable("GITHUB_RUN_ID").orElse("")
val evidenceWorkflowRunAttempt = providers.environmentVariable("GITHUB_RUN_ATTEMPT").orElse("")
val evidenceWorkflowEvent = providers.environmentVariable("GITHUB_EVENT_NAME").orElse("")
val evidenceWorkflowActor = providers.environmentVariable("GITHUB_ACTOR").orElse("")
val evidenceRunnerOs = providers.environmentVariable("RUNNER_OS").orElse("")
val evidenceRunnerArch = providers.environmentVariable("RUNNER_ARCH").orElse("")
val gradleVersion = gradle.gradleVersion

val generateEvidenceManifest by tasks.registering(GenerateEvidenceManifestTask::class) {
    group = "verification"
    description = "Creates an unsigned manifest binding CI provenance to the fixture and verifier transcript."
    dependsOn(verifyTraceEvidenceSmoke)
    fixtureReport.set(smokeFixtureReport)
    verifierTranscript.set(layout.buildDirectory.file("evidence/verifier-transcript.txt"))
    manifest.set(evidenceManifest)
    repository.set(sourceRepository)
    sourceRef.set(evidenceSourceRef)
    sourceSha.set(evidenceSourceSha)
    workflow.set(evidenceWorkflow)
    workflowRunId.set(evidenceWorkflowRunId)
    workflowRunAttempt.set(evidenceWorkflowRunAttempt)
    eventName.set(evidenceWorkflowEvent)
    actor.set(evidenceWorkflowActor)
    runnerOs.set(evidenceRunnerOs)
    runnerArch.set(evidenceRunnerArch)
    javaVersion.set(System.getProperty("java.version"))
    gradleVersion.set(gradle.gradleVersion)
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
    archiveFileName.set("qvlx-trace-verification-evidence-${project.version}.zip")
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

val packageExamples by tasks.registering(Zip::class) {
    group = "build"
    description = "Packages the live QVLx Trace example module without including it in the plugin JAR."
    archiveFileName.set("qvlx-trace-examples-${project.version}.zip")
    destinationDirectory.set(layout.buildDirectory.dir("examples"))
    from("examples/README.md") {
        into("examples")
    }
    from("examples/build.gradle.kts") {
        into("examples")
    }
    from("examples/src") {
        into("examples/src")
    }
    from("rust") {
        into("rust")
        exclude("target/**")
    }
    from("cpp") {
        into("cpp")
        exclude("cmake-build-*/**")
    }
    dependsOn(":examples:compileJava")
}
