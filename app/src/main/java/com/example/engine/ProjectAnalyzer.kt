package com.example.engine

import com.example.model.DiagnosticIssue
import com.example.model.DiagnosticSeverity
import com.example.model.ProjectAuditReport
import com.example.model.ProjectEntity
import java.io.File

object ProjectAnalyzer {

    fun analyzeProject(project: ProjectEntity, wwwDir: File): ProjectAuditReport {
        val issues = mutableListOf<DiagnosticIssue>()
        var idCounter = 1
        fun add(
            severity: DiagnosticSeverity,
            category: String,
            title: String,
            detail: String,
            filePath: String? = null,
            lineNumber: Int? = null
        ) {
            issues.add(
                DiagnosticIssue(
                    id = "audit_${idCounter++}",
                    severity = severity,
                    category = category,
                    title = title,
                    detail = detail,
                    filePath = filePath,
                    lineNumber = lineNumber
                )
            )
        }

        val allFiles = if (wwwDir.exists()) wwwDir.walkTopDown().filter { it.isFile }.toList() else emptyList()
        val totalSize = allFiles.sumOf { it.length() }
        val htmlFiles = allFiles.filter { it.extension.equals("html", true) || it.extension.equals("htm", true) }
        val cssFiles = allFiles.filter { it.extension.equals("css", true) }
        val jsFiles = allFiles.filter { it.extension.equals("js", true) || it.extension.equals("mjs", true) }
        val assetFiles = allFiles - htmlFiles.toSet() - cssFiles.toSet() - jsFiles.toSet()

        // 1. Manifest & Identity Checks
        val pkgRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
        if (!pkgRegex.matches(project.packageName.trim())) {
            add(
                DiagnosticSeverity.ERROR,
                "Manifest",
                "Invalid Android Package ID",
                "'${project.packageName}' is not a valid reverse-domain package ID (e.g. com.zenix.app)."
            )
        }
        if (project.name.isBlank()) {
            add(DiagnosticSeverity.ERROR, "Manifest", "Missing App Name", "Application name cannot be blank.")
        }
        if (project.versionCode < 1) {
            add(DiagnosticSeverity.ERROR, "Manifest", "Invalid Version Code", "Version code must be >= 1.")
        }

        // 2. Entry point & Web Files
        if (project.sourceUrl.isBlank()) {
            val homeFile = File(wwwDir, project.homepage.ifBlank { "index.html" })
            if (!homeFile.exists()) {
                add(
                    DiagnosticSeverity.ERROR,
                    "Structure",
                    "Homepage Missing",
                    "Configured entry file '${project.homepage}' does not exist in www/."
                )
            } else {
                add(
                    DiagnosticSeverity.SUCCESS,
                    "Structure",
                    "Entry Point Verified",
                    "Homepage '${project.homepage}' is present and ready for WebView loading.",
                    project.homepage,
                    1
                )
            }
        } else {
            if (!project.sourceUrl.startsWith("https://", true)) {
                add(
                    DiagnosticSeverity.WARNING,
                    "Security",
                    "Cleartext HTTP Website URL",
                    "Website URL uses HTTP instead of HTTPS. Modern Android apps prefer HTTPS."
                )
            }
        }

        // 3. HTML Validation & Accessibility & Asset Link Checks
        for (htmlFile in htmlFiles) {
            val rel = htmlFile.relativeTo(wwwDir).path.replace('\\', '/')
            val content = runCatching { htmlFile.readText() }.getOrDefault("")

            if (!content.contains("<!doctype", ignoreCase = true)) {
                add(DiagnosticSeverity.WARNING, "HTML", "Missing DOCTYPE", "Add <!DOCTYPE html> at line 1.", rel, 1)
            }
            if (!content.contains("viewport", ignoreCase = true)) {
                add(
                    DiagnosticSeverity.WARNING,
                    "Compatibility",
                    "Missing Mobile Viewport Meta",
                    "Add <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\"> for crisp scaling.",
                    rel,
                    1
                )
            }
            if (!content.contains("lang=", ignoreCase = true)) {
                add(DiagnosticSeverity.WARNING, "Accessibility", "Missing <html lang>", "Specify lang attribute (e.g. <html lang=\"en\">).", rel, 1)
            }

            // Accessibility: <img> without alt
            Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(content).forEach { m ->
                if (!m.value.contains("alt=", ignoreCase = true)) {
                    val line = content.substring(0, m.range.first).count { it == '\n' } + 1
                    add(DiagnosticSeverity.WARNING, "Accessibility", "Image missing alt text", "Add alt=\"...\" for screen reader support.", rel, line)
                }
            }

            // Broken local asset references (href / src)
            Regex("""(?:src|href)=["']([^"'#?:]+)["']""", RegexOption.IGNORE_CASE).findAll(content).forEach { m ->
                val ref = m.groupValues[1].trim()
                if (ref.isNotEmpty() &&
                    !ref.startsWith("http://", true) &&
                    !ref.startsWith("https://", true) &&
                    !ref.startsWith("data:", true) &&
                    !ref.startsWith("mailto:", true) &&
                    !ref.startsWith("tel:", true) &&
                    !ref.startsWith("javascript:", true)
                ) {
                    val parent = htmlFile.parentFile ?: wwwDir
                    val resolved = File(parent, ref.trimStart('/'))
                    val fallbackRoot = File(wwwDir, ref.trimStart('/'))
                    if (!resolved.exists() && !fallbackRoot.exists()) {
                        val line = content.substring(0, m.range.first).count { it == '\n' } + 1
                        add(
                            DiagnosticSeverity.ERROR,
                            "Assets",
                            "Broken Asset Reference: $ref",
                            "Referenced file '$ref' was not found in project www/ folder.",
                            rel,
                            line
                        )
                    }
                }
            }
        }

        // 4. CSS Brace Balance Check
        for (cssFile in cssFiles) {
            val rel = cssFile.relativeTo(wwwDir).path.replace('\\', '/')
            val text = runCatching { cssFile.readText() }.getOrDefault("")
            val opens = text.count { it == '{' }
            val closes = text.count { it == '}' }
            if (opens != closes) {
                add(
                    DiagnosticSeverity.ERROR,
                    "CSS",
                    "Unbalanced CSS Braces",
                    "Found $opens '{' and $closes '}' in $rel.",
                    rel,
                    1
                )
            }
        }

        // 5. JavaScript Brace & Safety Checks
        for (jsFile in jsFiles) {
            val rel = jsFile.relativeTo(wwwDir).path.replace('\\', '/')
            val text = runCatching { jsFile.readText() }.getOrDefault("")
            val opens = text.count { it == '{' }
            val closes = text.count { it == '}' }
            if (opens != closes) {
                add(
                    DiagnosticSeverity.ERROR,
                    "JavaScript",
                    "Unbalanced JS Braces",
                    "Found $opens '{' and $closes '}' in $rel.",
                    rel,
                    1
                )
            }
            if (text.contains("eval(")) {
                add(
                    DiagnosticSeverity.WARNING,
                    "Security",
                    "Avoid eval() in JavaScript",
                    "eval() poses XSS security risks in WebView apps.",
                    rel,
                    1
                )
            }
            if (!project.enableJavaScript) {
                add(
                    DiagnosticSeverity.WARNING,
                    "Compatibility",
                    "JavaScript Disabled in Config",
                    "Project contains '$rel', but 'Enable JavaScript' is OFF in Publish settings.",
                    rel,
                    1
                )
            }
        }

        // 6. Performance / Bundle Size Audit
        val largeFiles = allFiles.filter { it.length() > 2_000_000L }
        largeFiles.forEach { lf ->
            val rel = lf.relativeTo(wwwDir).path.replace('\\', '/')
            add(
                DiagnosticSeverity.WARNING,
                "Performance",
                "Large Asset (${lf.length() / 1024} KB)",
                "Consider compressing '$rel' to keep APK & AAB size lean.",
                rel
            )
        }

        val errorCount = issues.count { it.severity == DiagnosticSeverity.ERROR }
        val warningCount = issues.count { it.severity == DiagnosticSeverity.WARNING }
        val score = (100 - errorCount * 22 - warningCount * 6).coerceIn(0, 100)

        return ProjectAuditReport(
            projectName = project.name,
            readinessScore = score,
            isBuildReady = errorCount == 0,
            totalFiles = allFiles.size,
            totalBundleSizeBytes = totalSize,
            htmlCount = htmlFiles.size,
            cssCount = cssFiles.size,
            jsCount = jsFiles.size,
            assetCount = assetFiles.size,
            issues = issues
        )
    }
}
