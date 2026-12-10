package com.github.l34130.mise.core.execution.configuration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MiseTomlTaskRunConfigurationPathTest {
    @Test
    fun `test Windows task directory is converted to system independent absolute path`() {
        val miseCd =
            resolveMiseCd(
                projectBasePath = "C:\\Users\\dev\\project",
                expandedWorkingDirectory = "C:\\Users\\dev\\project\\.mise-tasks\\build",
            )

        assertEquals("C:/Users/dev/project/.mise-tasks/build", miseCd)
    }

    @Test
    fun `test Windows parent task directory remains absolute`() {
        val miseCd =
            resolveMiseCd(
                projectBasePath = "C:\\Users\\dev\\project\\module",
                expandedWorkingDirectory = "C:\\Users\\dev\\project\\.mise-tasks\\build",
            )

        assertEquals("C:/Users/dev/project/.mise-tasks/build", miseCd)
        assertFalse(miseCd.contains("\\"))
    }

    @Test
    fun `test Windows different drive task directory falls back to absolute path`() {
        val miseCd =
            resolveMiseCd(
                projectBasePath = "C:\\Users\\dev\\project",
                expandedWorkingDirectory = "D:\\tasks\\build",
            )

        assertEquals("D:/tasks/build", miseCd)
    }

    @Test
    fun `test Unix task directory remains absolute`() {
        val miseCd =
            resolveMiseCd(
                projectBasePath = "/home/dev/project",
                expandedWorkingDirectory = "/home/dev/project/.mise-tasks/build",
            )

        assertEquals("/home/dev/project/.mise-tasks/build", miseCd)
    }

    @Test
    fun `test WSL UNC task directory is converted to Linux path when mise runs in WSL`() {
        val miseCd =
            resolveMiseCd(
                projectBasePath = "\\\\wsl.localhost\\Ubuntu-24.04\\home\\dev\\project",
                expandedWorkingDirectory = "\\\\wsl.localhost\\Ubuntu-24.04\\home\\dev\\project",
                runsInWsl = true,
            )

        assertEquals("/home/dev/project", miseCd)
    }

    @Test
    fun `test WSL UNC relative task directory is converted to Linux path when mise runs in WSL`() {
        val miseCd =
            resolveMiseCd(
                projectBasePath = "//wsl.localhost/Ubuntu-24.04/home/dev/project",
                expandedWorkingDirectory = "frontend",
                runsInWsl = true,
            )

        assertEquals("/home/dev/project/frontend", miseCd)
    }

    @Test
    fun `test WSL UNC task directory is kept when mise runs natively on Windows`() {
        val miseCd =
            resolveMiseCd(
                projectBasePath = "//wsl.localhost/Ubuntu-24.04/home/dev/project",
                expandedWorkingDirectory = "//wsl.localhost/Ubuntu-24.04/home/dev/project",
            )

        assertEquals("//wsl.localhost/Ubuntu-24.04/home/dev/project", miseCd)
    }
}
