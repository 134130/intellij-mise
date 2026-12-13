package com.github.l34130.mise.core.command

import com.intellij.openapi.util.io.FileUtil

/**
 * Persist the installation mise selected for this project, never a shared version alias.
 * An alias can move independently of this project's lockfile.
 */
fun MiseDevTool.stableInstallPath(): String = resolvedInstallPath

/** Keep a mise-resolved executable under the exact install even if its path uses the version alias. */
fun MiseDevTool.toStablePath(path: String): String {
    val alias = aliasInstallPath() ?: return path
    val root = FileUtil.toSystemIndependentName(alias).trimEnd('/')
    val candidate = FileUtil.toSystemIndependentName(path)
    if (candidate != root && !candidate.startsWith("$root/")) return path
    return FileUtil.toSystemIndependentName(stableInstallPath()).trimEnd('/') + candidate.substring(root.length)
}

/** The sibling of [exactInstallPath] named after the requested version, or null if there is none to try. */
internal fun MiseDevTool.aliasInstallPath(exactInstallPath: String = resolvedInstallPath): String? {
    val requested = requestedVersion?.trim().orEmpty()
    if (requested.isEmpty() || requested == version) return null
    // Only plain names can be alias directories ("prefix:21", "ref:...", "path:..." cannot).
    if (requested == "." || requested == ".." || requested.any { it == '/' || it == '\\' || it == ':' }) return null

    val exact = exactInstallPath.trimEnd('/', '\\')
    val cut = maxOf(exact.lastIndexOf('/'), exact.lastIndexOf('\\'))
    if (cut <= 0) return null
    if (exact.substring(cut + 1) == requested) return null
    return exact.substring(0, cut + 1) + requested
}
