package com.qvlx.requirements

import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope

/**
 * Lexically scans C/C++ source and headers without depending on CLion Classic or Nova PSI.
 * Registered only through the optional CLion descriptor.
 */
class CppRequirementsScanner : TraceSourceScanner {
    override fun isRelevantPath(path: String): Boolean {
        if (!CppTraceFiles.isSupportedHost()) return false
        val portable = path.replace('\\', '/')
        return CppTraceFiles.SOURCE_EXTENSIONS.any { extension ->
            portable.endsWith(".$extension", ignoreCase = true)
        }
    }

    override fun scan(
        project: Project,
        config: RequirementsScanner.ScanConfig
    ): List<RequirementsScanner.CodeElementInfo> {
        if (!CppTraceFiles.isSupportedHost()) return emptyList()
        val projectFiles = mutableListOf<Occurrence>()
        val manager = PsiManager.getInstance(project)
        CppTraceFiles.SOURCE_EXTENSIONS.sorted().forEach { extension ->
            FilenameIndex.getAllFilesByExt(
                project,
                extension,
                GlobalSearchScope.projectScope(project)
            ).sortedBy(VirtualFile::getPath).forEach { file ->
                ProgressManager.checkCanceled()
                if (CppTraceFiles.isGeneratedBuildFile(file)) return@forEach
                val psiFile = manager.findFile(file) ?: return@forEach
                val location = CppTraceFiles.location(project, file)
                CppTraceFiles.analysis(psiFile).items.forEach { item ->
                    projectFiles += Occurrence(item, file, psiFile, location)
                }
            }
        }

        val merged = projectFiles
            .groupBy { occurrence ->
                val internalPath = if (occurrence.item.isFileLocal) occurrence.location.relativePath else ""
                occurrence.item.kind.elementType +
                    "\u0000" + occurrence.item.declarationKey +
                    "\u0000" + occurrence.item.conditions.joinToString("\u0000") +
                    "\u0000" + internalPath
            }
            .values
            .map(::merge)
            .filter { includes(it, config) }
        val names = uniqueNames(merged)
        val pointers = SmartPointerManager.getInstance(project)
        return merged.mapIndexed { index, candidate ->
            element(project, pointers, candidate, names[index])
        }
    }

    data class Occurrence(
        val item: CppTraceParser.Item,
        val file: VirtualFile,
        val psiFile: PsiFile,
        val location: CppTraceFiles.Location
    )

    private fun merge(occurrences: List<Occurrence>): Occurrence {
        val declaration = occurrences.minWithOrNull(
            compareBy<Occurrence>({ it.item.hasBody }, { it.location.relativePath }, { it.item.startOffset })
        ) ?: occurrences.first()
        val selected = occurrences
            .filter { it.item.marker != null }
            .minWithOrNull(compareBy({ !it.item.hasBody }, { it.location.relativePath }, { it.item.startOffset }))
            ?: declaration
        val knownVisibility = occurrences
            .filter { it.item.visibilityKnown }
            .map { it.item.isPublic }
            .distinct()
        return if (knownVisibility.isNotEmpty()) {
            selected.copy(item = selected.item.copy(isPublic = knownVisibility.all { it }))
        } else {
            selected
        }
    }

    companion object {
        fun includes(candidate: Occurrence, config: RequirementsScanner.ScanConfig): Boolean {
            val item = candidate.item
            return when {
                (item.isTest || candidate.location.isTestPath) && !config.includeTestClasses -> false
                item.kind.isValue && !config.includeFields -> false
                item.kind.isType -> true
                else -> item.isPublic || config.includePrivateMethods
            }
        }

        fun uniqueNames(candidates: List<Occurrence>): List<String> {
            val names = candidates.map {
                CppTraceNaming.qualifiedName(it.location.relativePath, it.item)
            }.toMutableList()
            candidates.indices
                .groupBy { candidates[it].item.kind.elementType to names[it] }
                .values
                .filter { it.size > 1 }
                .forEach { group ->
                    val conditions = group.map { index ->
                        candidates[index].item.conditions.joinToString("") { "[#if $it]" }
                    }
                    val distinctConditions = conditions.none(String::isEmpty) &&
                        conditions.toSet().size == conditions.size
                    group.forEachIndexed { ordinal, index ->
                        names[index] = if (distinctConditions) {
                            "${names[index]} ${conditions[ordinal]}"
                        } else {
                            "${names[index]} #${ordinal + 1}"
                        }
                    }
                }
            return names
        }

        private fun element(
            project: Project,
            pointers: SmartPointerManager,
            candidate: Occurrence,
            qualifiedName: String
        ): RequirementsScanner.CodeElementInfo {
            val item = candidate.item
            val evidence = CppTraceFiles.evidence(project, item.marker)
            val length = candidate.psiFile.textLength
            val start = item.startOffset.coerceIn(0, length)
            val end = item.endOffset.coerceIn(start, length)
            return RequirementsScanner.CodeElementInfo(
                psiElement = candidate.psiFile,
                elementPointer = pointers.createSmartPsiFileRangePointer(candidate.psiFile, TextRange(start, end)),
                virtualFile = candidate.file,
                startOffset = start,
                endOffset = end,
                elementName = CppTraceNaming.displayName(item),
                elementType = item.kind.elementType,
                fullyQualifiedName = qualifiedName,
                hasRequirements = item.marker != null,
                requirementIds = evidence.requirementIds,
                jiraUrls = evidence.resolvedUrls,
                requirementLinks = RequirementsScanner.resolveRequirementLinks(
                    project,
                    evidence.requirementIds,
                    evidence.explicitUrls
                ),
                level = evidence.classification,
                description = evidence.description,
                coverage = evidence.coverage,
                criticality = evidence.criticality,
                parentClassName = CppTraceNaming.parentName(item)
            )
        }

    }
}
