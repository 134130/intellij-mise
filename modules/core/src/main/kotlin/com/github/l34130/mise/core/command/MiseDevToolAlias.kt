package com.github.l34130.mise.core.command

import com.github.l34130.mise.core.util.isSameLocation
import com.intellij.openapi.util.io.FileUtil

/**
 * The install path to sync IDE settings to, so they follow `mise upgrade`.
 *
 * Next to each install, mise keeps alias symlinks named after requested versions
 * (e.g. `installs/java/temurin-21`, `installs/node/24`, `installs/node/lts`) and moves them
 * to the newest matching install. When the alias for [MiseDevTool.requestedVersion] exists and
 * currently points to the resolved install, this returns the alias; otherwise (no alias, or it
 * points elsewhere, e.g. a lockfile pins an older patch) it returns [MiseDevTool.resolvedInstallPath].
 *
 * Does file-system I/O.
 */
fun MiseDevTool.stableInstallPath(): String {
    val exact = resolvedInstallPath
    val alias = aliasInstallPath(exact) ?: return exact
    return if (isSameLocation(alias, exact)) alias else exact
}

/** Whether [stableInstallPath] is the version alias rather than the exact install. Does file-system I/O. */
fun MiseDevTool.followsVersionAlias(): Boolean = stableInstallPath() != resolvedInstallPath

/**
 * Maps [path] inside the resolved install (e.g. its `bin/node`) to the same path under
 * [stableInstallPath]. Returns [path] unchanged when it is not inside the install or there is no alias.
 *
 * Does file-system I/O.
 */
fun MiseDevTool.toStablePath(path: String): String {
    val exact = resolvedInstallPath
    val stable = stableInstallPath()
    if (stable == exact) return path

    val candidate = FileUtil.toSystemIndependentName(path)
    val stableRoot = FileUtil.toSystemIndependentName(stable).trimEnd('/')
    for (root in listOf(exact, installPath).map { FileUtil.toSystemIndependentName(it).trimEnd('/') }) {
        if (candidate == root || candidate.startsWith("$root/")) {
            return stableRoot + candidate.substring(root.length)
        }
    }
    return path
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
