package com.github.l34130.mise.idea.groovy

import com.github.l34130.mise.core.command.MiseDevTool
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.LibraryOrderEntry
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.roots.OrderRootType
import com.intellij.openapi.roots.libraries.Library
import com.intellij.openapi.roots.libraries.LibraryTablesRegistrar
import com.intellij.openapi.roots.ui.configuration.libraries.LibraryPresentationManager
import com.intellij.openapi.roots.ui.configuration.projectRoot.LibrariesContainerFactory
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.io.delete
import org.jetbrains.plugins.groovy.config.GroovyLibraryDescription
import java.lang.reflect.InvocationTargetException
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

class MiseProjectGroovySetupTest : BasePlatformTestCase() {
    private lateinit var installs: Path
    private val table get() = LibraryTablesRegistrar.getInstance().getLibraryTable(project)

    override fun setUp() {
        super.setUp()
        installs = Files.createTempDirectory("mise-groovy")
    }

    override fun tearDown() {
        try {
            ModuleRootModificationUtil.updateModel(module) { model ->
                model.orderEntries.filterIsInstance<LibraryOrderEntry>().forEach(model::removeOrderEntry)
            }
            WriteAction.run<Throwable> { table.libraries.forEach(table::removeLibrary) }
            installs.delete()
        } finally {
            super.tearDown()
        }
    }

    fun `test mise Groovy is offered by the Setup Library dialog`() {
        applySdk(groovy("6.0.1"))

        val container = LibrariesContainerFactory.createContainer(module)
        val offered =
            container.allLibraries.filter {
                LibraryPresentationManager.getInstance().isLibraryOfKind(it, container, GroovyLibraryDescription.getAllGroovyKinds())
            }
        assertEquals(listOf("groovy-6.0.1 (mise)"), offered.map { it.name })
        assertEquals(listOf("groovy-6.0.1.jar", "ivy-2.6.0.jar"), offered.single().jarNames())
    }

    fun `test modules follow a new version even after the old one is uninstalled`() {
        val old = groovy("6.0.1")
        applySdk(old)
        ModuleRootModificationUtil.addDependency(module, table.libraries.single())
        Path.of(old.installPath).delete()
        val new = groovy("6.0.2")

        assertTrue("$old should be replaced", status(new).contains("currentSdkPath=${old.installPath}"))
        applySdk(new)

        val entry = ModuleRootManager.getInstance(module).orderEntries.filterIsInstance<LibraryOrderEntry>().single()
        assertEquals("groovy-6.0.2 (mise)", entry.libraryName)
        assertEquals(listOf("groovy-6.0.2.jar", "ivy-2.6.0.jar"), entry.library!!.jarNames())
        assertEquals(1, table.libraries.size)
    }

    fun `test a Groovy library of the user is kept`() {
        val tool = groovy("6.0.2")
        addUserLibrary(groovy("4.0.29"))
        assertTrue(status(tool).contains("currentSdkVersion=null"))

        applySdk(tool)

        assertSameElements(table.libraries.map { it.name }, "groovy-4.0.29", "groovy-6.0.2 (mise)")
        assertEquals(listOf("groovy-4.0.29.jar"), table.getLibraryByName("groovy-4.0.29")!!.jarNames())
    }

    fun `test a user library for the same installation is enough`() {
        val tool = groovy("6.0.2")
        addUserLibrary(tool)

        assertTrue(status(tool).contains("UpToDate"))
    }

    fun `test a directory without Groovy is rejected`() {
        val home = Files.createDirectories(installs.resolve("broken"))

        val failure = runCatching { applySdk(tool("6.0.2", home)) }.exceptionOrNull()

        assertInstanceOf((failure as InvocationTargetException).targetException, IllegalStateException::class.java)
        assertEmpty(table.libraries)
    }

    private fun groovy(version: String): MiseDevTool {
        val home = installs.resolve(version)
        val lib = Files.createDirectories(home.resolve("lib"))
        for ((name, jarVersion) in listOf("groovy" to version, "ivy" to "2.6.0")) {
            val manifest = Manifest()
            manifest.mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            manifest.mainAttributes[Attributes.Name.IMPLEMENTATION_VERSION] = jarVersion
            JarOutputStream(Files.newOutputStream(lib.resolve("$name-$jarVersion.jar")), manifest).close()
        }
        return tool(version, home)
    }

    private fun tool(
        version: String,
        home: Path,
    ) = MiseDevTool(version = version, installPath = home.toString(), installed = true, active = true)

    private fun addUserLibrary(tool: MiseDevTool) =
        WriteAction.run<Throwable> {
            table.createLibrary("groovy-${tool.version}").modifiableModel.apply {
                addRoot("jar://${tool.installPath}/lib/groovy-${tool.version}.jar!/", OrderRootType.CLASSES)
                commit()
            }
        }

    private fun Library.jarNames() =
        getUrls(OrderRootType.CLASSES).map { it.removeSuffix("!/").substringAfterLast('/') }.sorted()

    private fun applySdk(tool: MiseDevTool) {
        invokeSetup("applySdkConfiguration", tool)
    }

    private fun status(tool: MiseDevTool): String = invokeSetup("checkSdkStatus", tool).toString()

    private fun invokeSetup(
        name: String,
        tool: MiseDevTool,
    ): Any {
        val method = MiseProjectGroovySetup::class.java.getDeclaredMethod(name, MiseDevTool::class.java, Project::class.java)
        method.isAccessible = true
        return method.invoke(MiseProjectGroovySetup(), tool, project)
    }
}
