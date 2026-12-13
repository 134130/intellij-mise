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
    fun `test stable install path stays exact even if the alias already points to the install`() {
        val installs = tmp.newFolder("node")
        val exact = File(installs, "24.24.0").apply { mkdirs() }
        assumeTrue(symlink(File(installs, "24").toPath(), Path.of("./24.24.0")))

        val t = tool("24", "24.24.0", exact.path)
        assertEquals(exact.path, t.stableInstallPath())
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
    fun `test aliased paths are mapped back to the exact install`() {
        val installs = tmp.newFolder("node")
        val exact = File(installs, "24.24.0").apply { mkdirs() }
        assumeTrue(symlink(File(installs, "24").toPath(), Path.of("./24.24.0")))

        val t = tool("24", "24.24.0", exact.path)
        val alias = File(installs, "24").path.replace('\\', '/')
        val exactBin = File(exact, "bin/node").path.replace('\\', '/')
        assertEquals(exactBin, t.toStablePath("$alias/bin/node"))
        assertEquals(exactBin, t.toStablePath(exactBin))
        assertEquals("/usr/bin/node", t.toStablePath("/usr/bin/node"))
    }

    @Test
    fun `test saved JDK home preserves the locked install after a shared alias moves`() {
        val installs = tmp.newFolder("java").toPath()
        val locked = Files.createDirectory(installs.resolve("temurin-21.0.12"))
        val newer = Files.createDirectory(installs.resolve("temurin-21.0.13"))
        val alias = installs.resolve("temurin-21")
        assumeTrue(symlink(alias, locked.fileName))

        // Model the mise result for a project that still resolves to the locked version.
        val t = tool("temurin-21", "temurin-21.0.12", locked.toString())
        val configuredHome = Path.of(t.stableInstallPath())
        assertEquals(locked.toRealPath(), configuredHome.toRealPath())

        Files.delete(alias)
        Files.createSymbolicLink(alias, newer.fileName)

        assertEquals("The saved SDK home must still resolve to the locked JDK", locked.toRealPath(), configuredHome.toRealPath())
    }

    @Test
    fun `test saved Node interpreter preserves the locked install after a shared alias moves`() {
        val installs = tmp.newFolder("node").toPath()
        fun install(version: String): Path =
            Files.createFile(Files.createDirectories(installs.resolve(version).resolve("bin")).resolve("node"))

        val locked = install("24.22.3")
        val newer = install("24.24.0")
        val alias = installs.resolve("24")
        assumeTrue(symlink(alias, installs.relativize(locked.parent.parent)))

        val t = tool("24", "24.22.3", locked.parent.parent.toString())
        val configuredInterpreter = Path.of(t.toStablePath(locked.toString()))
        assertEquals(locked.toRealPath(), configuredInterpreter.toRealPath())

        Files.delete(alias)
        Files.createSymbolicLink(alias, installs.relativize(newer.parent.parent))

        assertEquals(
            "The saved interpreter must still resolve to the locked Node executable",
            locked.toRealPath(),
            configuredInterpreter.toRealPath(),
        )
        assertEquals(locked.toRealPath(), Path.of(t.toStablePath(alias.resolve("bin/node").toString())).toRealPath())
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
