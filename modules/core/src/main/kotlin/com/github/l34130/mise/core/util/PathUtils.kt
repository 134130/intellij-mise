package com.github.l34130.mise.core.util

import com.intellij.ide.impl.ProjectUtil
import com.intellij.openapi.components.PathMacroManager
import com.intellij.openapi.components.service
import com.intellij.openapi.project.BaseProjectDirectories.Companion.getBaseDirectories
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.getPresentablePath
import com.intellij.openapi.util.io.FileUtil
import com.intellij.openapi.util.text.StringUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.util.PathUtil
import com.intellij.util.application
import java.io.File
import java.nio.file.Path

fun Project.baseDirectory(): String {
    if (application.isUnitTestMode) {
        return getBaseDirectories().first().path
    }
    return this.presentableUrl ?: this.service<PathMacroManager>().collapsePath($$"$PROJECT_DIR$")
}

fun presentablePath(
    project: Project?,
    path: String,
): String {
    val projectHomeUrl: String = PathUtil.toSystemDependentName(project?.basePath ?: ProjectUtil.getBaseDir())
    if (path.startsWith(projectHomeUrl)) {
        return StringUtil.ELLIPSIS + path.substring(projectHomeUrl.length)
    }

    return getPresentablePath(path)
}

fun getRelativePath(
    base: VirtualFile,
    file: VirtualFile,
): String? = getRelativePath(base.path, file.path)

fun getRelativePath(
    basePath: String,
    filePath: String,
): String? {
    val systemIndependentBasePath = FileUtil.toSystemIndependentName(basePath)
    val systemIndependentFilePath = FileUtil.toSystemIndependentName(filePath)
    val relativePath = FileUtil.getRelativePath(systemIndependentBasePath, systemIndependentFilePath, '/')
    return relativePath?.let(FileUtil::toSystemDependentName)
}

/**
 * Whether both paths point to the same location, following symlinks where the file system allows,
 * e.g. mise's `installs/java/temurin-21` alias symlink and the install it points to.
 * Falls back to comparing the paths as written when they cannot be resolved. Does file-system I/O.
 */
fun isSameLocation(
    path1: String?,
    path2: String?,
): Boolean {
    if (path1.isNullOrBlank() || path2.isNullOrBlank()) return false
    if (FileUtil.filesEqual(File(path1), File(path2))) return true
    return try {
        Path.of(path1).toRealPath() == Path.of(path2).toRealPath()
    } catch (_: Exception) {
        false
    }
}
