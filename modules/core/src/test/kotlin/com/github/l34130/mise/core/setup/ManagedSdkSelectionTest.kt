package com.github.l34130.mise.core.setup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedSdkSelectionTest {
    private val request = listOf("maven", "", "/project/mise.toml", "3.9")
    private val home = "/mise/maven/3.9.16/apache-maven-3.9.16"
    private val saved = (request + home).toTypedArray()

    @Test
    fun `test same request may refresh only its managed home`() {
        assertTrue(isManagedSdkSelection(saved, request, home))
        assertFalse(isManagedSdkSelection(saved, request, "/custom/maven"))
        assertFalse(isManagedSdkSelection(saved, request, "/mise/maven/3.9/apache-maven-3.9.16"))
        assertFalse(isManagedSdkSelection(saved, request, null))
        assertFalse(isManagedSdkSelection(null, request, home))
    }

    @Test
    fun `test changing environment source or version request does not inherit management`() {
        assertFalse(isManagedSdkSelection(saved, listOf("maven", "dev", "/project/mise.toml", "3.9"), home))
        assertFalse(isManagedSdkSelection(saved, listOf("maven", "", "/other/mise.toml", "3.9"), home))
        assertFalse(isManagedSdkSelection(saved, listOf("maven", "", "/project/mise.toml", "4"), home))
    }

    @Test
    fun `test equivalent Windows path separators retain management`() {
        val windowsHome = "C:/mise/apache-maven-3.9.16"
        val windowsSelection = (request + windowsHome).toTypedArray()
        assertTrue(isManagedSdkSelection(windowsSelection, request, windowsHome.replace('/', '\\')))
    }
}
