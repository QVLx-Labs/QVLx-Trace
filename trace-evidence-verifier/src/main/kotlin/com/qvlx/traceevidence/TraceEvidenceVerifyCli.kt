package com.qvlx.traceevidence

import java.nio.file.Path
import kotlin.system.exitProcess

object TraceEvidenceVerifyCli {
    fun run(
        args: Array<String>,
        out: Appendable = System.out,
        err: Appendable = System.err
    ): Int {
        val parsed = try {
            parse(args)
        } catch (exception: IllegalArgumentException) {
            err.appendLine(exception.message)
            err.appendLine(
                "Usage: verify-trace-evidence [--fail-on-drift=true|false] " +
                    "[--fail-on-format=true|false] [--fail-on-policy=true|false] " +
                    "<current-report.json> [<baseline-report.json>]"
            )
            return TraceEvidenceExitCode.FORMAT_ERROR.code
        }
        val (options, positional) = parsed
        val currentPath = try {
            Path.of(positional[0])
        } catch (exception: IllegalArgumentException) {
            return formatError(
                out,
                "invalid current report path: ${exception.message}",
                positional[0],
                null,
                options
            )
        }
        val baselineArgument = positional.getOrNull(1)
        val baselinePath = try {
            baselineArgument?.let(Path::of)
        } catch (exception: IllegalArgumentException) {
            return formatError(
                out,
                "invalid baseline report path: ${exception.message}",
                positional[0],
                baselineArgument,
                options
            )
        }
        val result = TraceEvidenceVerifier.verifyFiles(currentPath, baselinePath, options)
        out.appendLine(result.renderText())
        return result.exitCode.code
    }

    private fun formatError(
        out: Appendable,
        message: String,
        currentPath: String,
        baselinePath: String?,
        options: TraceEvidenceVerificationOptions
    ): Int {
        out.appendLine(
            TraceEvidenceVerificationResult(
                exitCode = if (options.failOnFormat) {
                    TraceEvidenceExitCode.FORMAT_ERROR
                } else {
                    TraceEvidenceExitCode.SUCCESS
                },
                currentPath = currentPath,
                baselinePath = baselinePath,
                report = null,
                diff = null,
                policyGaps = emptyList(),
                formatErrors = listOf(message)
            ).renderText()
        )
        return if (options.failOnFormat) {
            TraceEvidenceExitCode.FORMAT_ERROR.code
        } else {
            TraceEvidenceExitCode.SUCCESS.code
        }
    }

    private fun parse(
        args: Array<String>
    ): Pair<TraceEvidenceVerificationOptions, List<String>> {
        var failOnDrift = false
        var failOnFormat = true
        var failOnPolicy = true
        val seen = mutableSetOf<String>()
        val positional = mutableListOf<String>()
        args.forEach { argument ->
            if (argument.startsWith("--")) {
                val (name, rawValue) = argument.split('=', limit = 2)
                    .takeIf { it.size == 2 }
                    ?: throw IllegalArgumentException("invalid option '$argument'")
                if (name !in setOf("--fail-on-drift", "--fail-on-format", "--fail-on-policy")) {
                    throw IllegalArgumentException("unknown option '$name'")
                }
                if (!seen.add(name)) {
                    throw IllegalArgumentException("option '$name' was specified more than once")
                }
                val value = when (rawValue.lowercase()) {
                    "true" -> true
                    "false" -> false
                    else -> throw IllegalArgumentException("$name expects true or false, found '$rawValue'")
                }
                when (name) {
                    "--fail-on-drift" -> failOnDrift = value
                    "--fail-on-format" -> failOnFormat = value
                    "--fail-on-policy" -> failOnPolicy = value
                }
            } else {
                positional += argument
            }
        }
        if (positional.isEmpty() || positional.size > 2) {
            throw IllegalArgumentException("expected one current report and at most one baseline report")
        }
        return TraceEvidenceVerificationOptions(
            failOnDrift = failOnDrift,
            failOnFormat = failOnFormat,
            failOnPolicy = failOnPolicy
        ) to positional
    }
}

fun main(args: Array<String>) {
    exitProcess(TraceEvidenceVerifyCli.run(args))
}
