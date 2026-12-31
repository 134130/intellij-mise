package com.github.l34130.mise.core.setup

import com.github.l34130.mise.core.cache.MiseCacheService
import com.github.l34130.mise.core.command.MiseDevTool
import com.github.l34130.mise.core.command.MiseDevToolName
import com.github.l34130.mise.core.command.MiseExecutableInfo
import com.github.l34130.mise.core.command.MiseExecutableManager
import com.github.l34130.mise.core.command.MiseVersion
import com.github.l34130.mise.core.processOutput
import com.github.l34130.mise.core.util.markProjectCacheReady
import com.github.l34130.mise.core.withMiseCommandLineExecutor
import com.intellij.ide.util.PropertiesComponent
import com.intellij.openapi.components.service
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import kotlinx.coroutines.runBlocking
import kotlin.reflect.KClass

class AbstractProjectSdkSetupTest : BasePlatformTestCase() {
    override fun runInDispatchThread(): Boolean = false

    override fun setUp() {
        super.setUp()
        project.markProjectCacheReady()
        val cache = project.service<MiseCacheService>()
        cache.invalidateAllCommands()
        cache.invalidateAllExecutables()
        cache.getOrComputeExecutable(MiseExecutableManager.EXECUTABLE_KEY) {
            MiseExecutableInfo("mise", MiseVersion(2026, 1, 1))
        }
    }

    override fun tearDown() {
        try {
            listOf(JavaSetup::class, GroovySetup::class).forEach {
                PropertiesComponent.getInstance(project).unsetValue(managedKey(it))
            }
            project.service<MiseCacheService>().invalidateAllCommands()
            project.service<MiseCacheService>().invalidateAllExecutables()
        } finally {
            super.tearDown()
        }
    }

    fun `test each setup remembers its own managed SDK`() {
        val tools = listOf("java", "groovy").joinToString(",", "{", "}") {
            """"$it":[{"version":"1.0.1","requested_version":"1","install_path":"/mise/$it/1.0.1","installed":true,"active":true}]"""
        }

        withMiseCommandLineExecutor(
            executor = { commandLine, _ ->
                processOutput(stdout = if ("--local" in commandLine.parametersList.list) tools else "{}")
            },
        ) {
            runBlocking {
                JavaSetup().reload(project)
                GroovySetup().reload(project)
            }
        }

        assertEquals(listOf("java", "", "", "1", "/mise/java/1.0.1"), managedSelection(JavaSetup::class))
        assertEquals(listOf("groovy", "", "", "1", "/mise/groovy/1.0.1"), managedSelection(GroovySetup::class))
    }

    private fun managedKey(setup: KClass<*>) = "mise.sdk.managed.${setup.java.name}"

    private fun managedSelection(setup: KClass<*>) =
        PropertiesComponent.getInstance(project).getValues(managedKey(setup))?.toList()

    private class JavaSetup : TestSetup("java")

    private class GroovySetup : TestSetup("groovy")

    private abstract class TestSetup(
        private val toolName: String,
    ) : AbstractProjectSdkSetup() {
        suspend fun reload(project: Project) = runSdkConfigurationCheck(project, isUserInteraction = true, forceRefresh = false)

        override fun getDevToolName(project: Project) = MiseDevToolName(toolName)

        override fun checkSdkStatus(
            tool: MiseDevTool,
            project: Project,
        ): SdkStatus = SdkStatus.NeedsUpdate(null, tool.installPath, tracksManagedPath = true)

        override fun applySdkConfiguration(
            tool: MiseDevTool,
            project: Project,
        ) = ApplySdkResult(toolName, tool.version, tool.installPath)

        override fun <T : Configurable> getConfigurableClass(): KClass<out T>? = null
    }
}
