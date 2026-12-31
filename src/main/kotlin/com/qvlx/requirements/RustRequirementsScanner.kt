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
 * Scans Rust items in project content for `#[requirements(...)]` and
 * `/// @requirements(...)` markers. Registered only when the Rust plugin is present.
 *
 * Mapping to the shared scan scope: functions, methods, and associated items are
 * "private" without `pub` (trait items follow their trait; trait-impl items are
 * public); `const`/`static` items are "fields"; `#[test]`/`#[bench]` items,
 * `cfg(test)` code, `tests/`, `benches/`, and IDE test roots are "tests".
 * Types are always scanned, like Java classes.
 */
class RustRequirementsScanner : TraceSourceScanner {

    override fun isRelevantPath(path: String): Boolean {
        val portable = path.replace('\\', '/')
        return portable.endsWith(".rs", ignoreCase = true) || portable.substringAfterLast('/') == "Cargo.toml"
    }

    override fun scan(
        project: Project,
        config: RequirementsScanner.ScanConfig
    ): List<RequirementsScanner.CodeElementInfo> {
        val psiManager = PsiManager.getInstance(project)
        val locator = RustTraceFiles.CrateLocator(project)
        val candidates = mutableListOf<Candidate>()
        FilenameIndex.getAllFilesByExt(project, "rs", GlobalSearchScope.projectScope(project))
            .sortedBy(VirtualFile::getPath)
            .forEach { file ->
                ProgressManager.checkCanceled()
                val psiFile = psiManager.findFile(file) ?: return@forEach
                val location = locator.locate(file)
                RustTraceFiles.analysis(psiFile).items
                    .forEach { candidates += Candidate(it, file, psiFile, location) }
            }
        val names = qualifiedNames(candidates)
        val pointers = SmartPointerManager.getInstance(project)
        return candidates.mapIndexedNotNull { index, candidate ->
            if (includes(candidate.item, candidate.location.isTestPath, config)) {
                element(project, pointers, candidate, names[index])
            } else {
                null
            }
        }
    }

    private data class Candidate(
        val item: RustTraceParser.Item,
        val file: VirtualFile,
        val psiFile: PsiFile,
        val location: RustTraceFiles.Location
    )

    private fun element(
        project: Project,
        pointers: SmartPointerManager,
        candidate: Candidate,
        qualifiedName: String
    ): RequirementsScanner.CodeElementInfo {
        val item = candidate.item
        val evidence = RustTraceFiles.evidence(project, item.marker)
        val length = candidate.psiFile.textLength
        val start = item.startOffset.coerceIn(0, length)
        val end = item.endOffset.coerceIn(start, length)
        return RequirementsScanner.CodeElementInfo(
            psiElement = candidate.psiFile,
            elementPointer = pointers.createSmartPsiFileRangePointer(candidate.psiFile, TextRange(start, end)),
            virtualFile = candidate.file,
            startOffset = start,
            endOffset = end,
            elementName = RustTraceNaming.displayName(item),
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
            parentClassName = RustTraceNaming.parentName(candidate.location.modulePath, item)
        )
    }

    companion object {
        fun includes(
            item: RustTraceParser.Item,
            isTestPath: Boolean,
            config: RequirementsScanner.ScanConfig
        ): Boolean = when {
            (item.isTest || isTestPath) && !config.includeTestClasses -> false
            item.kind.isValue && !config.includeFields -> false
            item.kind.isType -> true
            else -> item.isPublic || config.includePrivateMethods
        }

        /**
         * Resolves through the production scan so duplicate `cfg`/source identities
         * use exactly the same FQN that appears in the trace table.
         */
        internal fun scannedIdentity(
            project: Project,
            file: VirtualFile,
            item: RustTraceParser.Item,
            config: RequirementsScanner.ScanConfig
        ): String? = RustRequirementsScanner().scan(project, config).firstOrNull { entry ->
            entry.virtualFile == file &&
                entry.startOffset == item.startOffset &&
                entry.endOffset == item.endOffset
        }?.fullyQualifiedName

        /**
         * Qualified names, made unique when `cfg` alternatives or macro-free duplicates
         * share a path: by their `cfg` predicates when those differ, otherwise by
         * occurrence order (file path, then offset).
         */
        private fun qualifiedNames(candidates: List<Candidate>): List<String> {
            val names = candidates.map { RustTraceNaming.qualifiedName(it.location.modulePath, it.item) }.toMutableList()
            candidates.indices
                .groupBy { candidates[it].item.kind.elementType to names[it] }
                .values
                .filter { it.size > 1 }
                .forEach { group ->
                    val suffixes = group.map { index ->
                        candidates[index].item.cfg.joinToString("") { "[cfg($it)]" }
                    }
                    val distinctCfg = suffixes.none(String::isEmpty) && suffixes.toSet().size == suffixes.size
                    group.forEachIndexed { ordinal, index ->
                        names[index] = if (distinctCfg) {
                            "${names[index]} ${suffixes[ordinal]}"
                        } else {
                            "${names[index]} #${ordinal + 1}"
                        }
                    }
                }
            return names
        }
    }
}
