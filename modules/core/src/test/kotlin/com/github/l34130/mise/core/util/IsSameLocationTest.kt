package com.github.l34130.mise.core.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class IsSameLocationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `test same path is same location`() {
        val dir = tmp.newFolder("temurin-21.0.13").path
        assertTrue(isSameLocation(dir, dir))
    }

    @Test
    fun `test relative alias symlink is same location as its target`() {
        val target = tmp.newFolder("temurin-21.0.13")
        val link = tmp.root.toPath().resolve("temurin-21")
        assumeTrue(createSymlink(link, Path.of("./temurin-21.0.13")))

        assertTrue(isSameLocation(link.toString(), target.path))
        assertTrue(isSameLocation(target.path, link.toString()))
    }

    @Test
    fun `test different directories are not the same location`() {
        val a = tmp.newFolder("temurin-21.0.12").path
        val b = tmp.newFolder("temurin-21.0.13").path
        assertFalse(isSameLocation(a, b))
    }

    @Test
    fun `test missing or blank paths are not the same location`() {
        val dir = tmp.newFolder("temurin-21.0.13").path
        assertFalse(isSameLocation(null, dir))
        assertFalse(isSameLocation("", dir))
        assertFalse(isSameLocation(tmp.root.resolve("does-not-exist").path, dir))
    }

    private fun createSymlink(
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
