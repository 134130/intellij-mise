package com.github.l34130.mise.core.command

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.io.path.createTempDirectory
import kotlin.io.path.pathString
import kotlin.io.path.writeText

class MiseCommandLineHelperSpawnablePathTest {
    private lateinit var dir: Path

    @Before
    fun setUp() {
        dir = createTempDirectory("mise-which")
    }

    @After
    fun tearDown() {
        Files.walk(dir).sorted(Comparator.reverseOrder()).forEach(Files::delete)
    }

    @Test
    fun `prefers cmd sibling over shebang script`() {
        val script = dir.resolve("npm").apply { writeText("#!/usr/bin/env bash\n") }
        val cmd = dir.resolve("npm.cmd").createFile()

        assertEquals(cmd.pathString, resolve(script))
    }

    @Test
    fun `prefers exe over cmd`() {
        val script = dir.resolve("tool").createFile()
        dir.resolve("tool.cmd").createFile()
        val exe = dir.resolve("tool.exe").createFile()

        assertEquals(exe.pathString, resolve(script))
    }

    @Test
    fun `replaces non-spawnable extension with spawnable sibling`() {
        val ps1 = dir.resolve("npm.ps1").createFile()
        val cmd = dir.resolve("npm.cmd").createFile()

        assertEquals(cmd.pathString, resolve(ps1))
    }

    @Test
    fun `keeps path that is already spawnable`() {
        val exe = dir.resolve("node.exe").createFile()
        dir.resolve("node.cmd").createFile()

        assertEquals(exe.pathString, resolve(exe))
    }

    @Test
    fun `keeps path when no spawnable sibling exists`() {
        val script = dir.resolve("yarn").createFile()

        assertEquals(script.pathString, resolve(script))
    }

    @Test
    fun `keeps path on non-windows`() {
        val script = dir.resolve("npm").createFile()
        dir.resolve("npm.cmd").createFile()

        assertEquals(script.pathString, MiseCommandLineHelper.resolveWindowsSpawnablePath(script.pathString, isWindows = false))
    }

    @Test
    fun `keeps wsl unc path`() {
        val unc = """\\wsl.localhost\Ubuntu\home\user\.local\share\mise\installs\node\22.0.0\bin\npm"""

        assertEquals(unc, MiseCommandLineHelper.resolveWindowsSpawnablePath(unc, isWindows = true))
    }

    private fun resolve(path: Path): String = MiseCommandLineHelper.resolveWindowsSpawnablePath(path.pathString, isWindows = true)
}
