package com.github.l34130.mise.core.command

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

class MiseDevToolAliasTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun tool(
        requested: String?,
        version: String,
        installPath: String,
    ) = MiseDevTool(
        version = version,
        requestedVersion = requested,
        installPath = installPath,
        installed = true,
        active = true,
    )

    @Test
    fun `test alias path is the sibling named after the requested version`() {
        val t = tool("temurin-21", "temurin-21.0.13.1+2.0.LTS", "/home/u/.local/share/mise/installs/java/temurin-21.0.13.1+2.0.LTS")
        assertEquals("/home/u/.local/share/mise/installs/java/temurin-21", t.aliasInstallPath())
    }

    @Test
    fun `test no alias for exact, blank or non-directory requested versions`() {
        val path = "/mise/installs/node/24.24.0"
        assertNull(tool(null, "24.24.0", path).aliasInstallPath())
        assertNull(tool("", "24.24.0", path).aliasInstallPath())
        assertNull(tool("24.24.0", "24.24.0", path).aliasInstallPath())
        assertNull(tool("prefix:24", "24.24.0", path).aliasInstallPath())
        assertNull(tool("path:/opt/node", "24.24.0", path).aliasInstallPath())
        assertNull(tool("..", "24.24.0", path).aliasInstallPath())
    }

    @Test
    fun `test stable install path uses an alias that points to the install`() {
        val installs = tmp.newFolder("node")
        val exact = File(installs, "24.24.0").apply { mkdirs() }
        assumeTrue(symlink(File(installs, "24").toPath(), Path.of("./24.24.0")))

        val t = tool("24", "24.24.0", exact.path)
        assertEquals(File(installs, "24").path, t.stableInstallPath())
    }

    @Test
    fun `test stable install path keeps the exact install when the alias points elsewhere`() {
        val installs = tmp.newFolder("node")
        val exact = File(installs, "24.22.3").apply { mkdirs() }
        File(installs, "24.24.0").mkdirs()
        // e.g. a lockfile pins 24.22.3 while the alias already moved to 24.24.0
        assumeTrue(symlink(File(installs, "24").toPath(), Path.of("./24.24.0")))

        val t = tool("24", "24.22.3", exact.path)
        assertEquals(exact.path, t.stableInstallPath())
    }

    @Test
    fun `test stable install path keeps the exact install when there is no alias`() {
        val exact = File(tmp.newFolder("node"), "24.24.0").apply { mkdirs() }
        val t = tool("24", "24.24.0", exact.path)
        assertEquals(exact.path, t.stableInstallPath())
    }

    @Test
    fun `test paths inside the install are mapped under the alias`() {
        val installs = tmp.newFolder("node")
        val exact = File(installs, "24.24.0").apply { mkdirs() }
        assumeTrue(symlink(File(installs, "24").toPath(), Path.of("./24.24.0")))

        val t = tool("24", "24.24.0", exact.path)
        val alias = File(installs, "24").path.replace('\\', '/')
        assertEquals("$alias/bin/node", t.toStablePath(File(exact, "bin/node").path))
        assertEquals("/usr/bin/node", t.toStablePath("/usr/bin/node"))
    }

    private fun symlink(
        link: Path,
        target: Path,
    ): Boolean =
        try {
            Files.createSymbolicLink(link, target)
            true
        } catch (_: Exception) {
            false // e.g. Windows without the symlink privilege
        }
}
