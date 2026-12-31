package com.github.l34130.mise.idea.groovy

import com.github.l34130.mise.core.command.MiseDevTool
import com.github.l34130.mise.core.command.MiseDevToolName
import com.github.l34130.mise.core.command.stableInstallPath
import com.github.l34130.mise.core.setup.AbstractProjectSdkSetup
import com.github.l34130.mise.core.util.isSameLocation
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.application.runReadActionBlocking
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.OrderRootType
import com.intellij.openapi.roots.libraries.Library
import com.intellij.openapi.roots.libraries.LibraryTablesRegistrar
import com.intellij.openapi.roots.ui.configuration.libraryEditor.NewLibraryEditor
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.platform.backend.observation.Observation
import com.intellij.util.PathUtil
import org.jetbrains.plugins.groovy.config.GroovyConfigUtils
import org.jetbrains.plugins.groovy.config.GroovyLibraryDescription
import kotlin.reflect.KClass

class MiseProjectGroovySetup : AbstractProjectSdkSetup() {

    override suspend fun execute(project: Project) {
        Observation.awaitConfiguration(project)
        super.execute(project)
    }

    override fun getDevToolName(project: Project) = MiseDevToolName("groovy")

    override fun checkSdkStatus(
        tool: MiseDevTool,
        project: Project,
    ): SdkStatus {
        val home = tool.stableInstallPath()
        val (homes, managed) =
            runReadActionBlocking {
                val libraries = LibraryTablesRegistrar.getInstance().getLibraryTable(project).libraries
                libraries.mapNotNull { it.groovyHome() } to
                    libraries.firstOrNull { it.isMiseGroovy() }?.let { it.name to it.groovyHome() }
            }
        if (homes.any { isSameLocation(it, home) }) return SdkStatus.UpToDate

        return SdkStatus.NeedsUpdate(
            currentSdkVersion = managed?.first,
            requestedInstallPath = home,
            tracksManagedPath = true,
            currentSdkPath = managed?.second,
        )
    }

    override fun applySdkConfiguration(
        tool: MiseDevTool,
        project: Project,
    ): ApplySdkResult {
        val home = tool.stableInstallPath()
        // Without a version, GroovyLibraryDescription would report the problem in a modal dialog.
        val version = GroovyConfigUtils.getInstance().getSDKVersionOrNull(home)
        val sdkHome = LocalFileSystem.getInstance().refreshAndFindFileByPath(home)
        val configuration =
            if (version == null || sdkHome == null) {
                null
            } else {
                GroovyLibraryDescription().createLibraryConfiguration(null, sdkHome)
            }
        checkNotNull(configuration) { "'$home' is not a Groovy SDK" }
        val libraryName = "$LIBRARY_PREFIX$version$LIBRARY_SUFFIX"
        val roots = NewLibraryEditor().also(configuration::addRoots)

        WriteAction.runAndWait<Throwable> {
            val table = LibraryTablesRegistrar.getInstance().getLibraryTable(project)
            // Update the library in place, so modules that already use it follow the new version.
            val library = table.libraries.firstOrNull { it.isMiseGroovy() } ?: table.createLibrary(libraryName)
            library.modifiableModel.apply {
                name = libraryName
                for (rootType in listOf(OrderRootType.CLASSES, OrderRootType.SOURCES)) {
                    getUrls(rootType).forEach { removeRoot(it, rootType) }
                    roots.getUrls(rootType).forEach { addRoot(it, rootType) }
                }
                commit()
            }
        }
        return ApplySdkResult(sdkName = libraryName, sdkVersion = tool.displayVersion, sdkPath = home)
    }

    override fun <T : Configurable> getConfigurableClass(): KClass<out T>? = null

    private fun Library.isMiseGroovy(): Boolean =
        name?.let { it.startsWith(LIBRARY_PREFIX) && it.endsWith(LIBRARY_SUFFIX) } == true

    private fun Library.groovyHome(): String? =
        getUrls(OrderRootType.CLASSES)
            .map { VfsUtilCore.urlToPath(it).removeSuffix("!/") }
            .firstOrNull { GroovyConfigUtils.GROOVY_JAR_PATTERN.matcher(PathUtil.getFileName(it)).matches() }
            ?.let { PathUtil.getParentPath(PathUtil.getParentPath(it)) }

    private companion object {
        const val LIBRARY_PREFIX = "groovy-"
        const val LIBRARY_SUFFIX = " (mise)"
    }
}
