package com.github.l34130.mise.idea.jdk

import com.github.l34130.mise.core.command.MiseDevTool
import com.github.l34130.mise.core.command.MiseDevToolName
import com.github.l34130.mise.core.command.stableInstallPath
import com.github.l34130.mise.core.setup.AbstractProjectSdkSetup
import com.github.l34130.mise.core.util.isSameLocation
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.Project
import com.intellij.openapi.projectRoots.JavaSdk
import com.intellij.openapi.projectRoots.ProjectJdkTable
import com.intellij.openapi.projectRoots.Sdk
import com.intellij.openapi.roots.JavadocOrderRootType
import com.intellij.openapi.roots.LanguageLevelProjectExtension
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.util.io.FileUtil
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.reflect.KClass

class MiseProjectJdkSetup : AbstractProjectSdkSetup() {
    override fun getDevToolName(project: Project) = MiseDevToolName("java")

    override fun checkSdkStatus(
        tool: MiseDevTool,
        project: Project,
    ): SdkStatus {
        val currentSdk = ProjectRootManager.getInstance(project).projectSdk
        val newSdk = tool.asJavaSdk()

        if (currentSdk == null) {
            return SdkStatus.NeedsUpdate(
                currentSdkVersion = null,
                requestedInstallPath = newSdk.homePath ?: tool.resolvedInstallPath,
                tracksManagedPath = true,
            )
        }

        if (isSameLocation(currentSdk.homePath, newSdk.homePath)) {
            return SdkStatus.UpToDate
        }

        val displayVersion =
            if (currentSdk.sdkType is JavaSdk) {
                val javaSdk = JavaSdk.getInstance()
                val canonicalName = currentSdk.homePath?.let { javaSdk.suggestSdkName(null, it) } ?: currentSdk.name
                val version = sanitizeVersion(javaSdk.getVersionString(currentSdk))
                if (version != null) {
                    "$canonicalName ($version)"
                } else {
                    canonicalName
                }
            } else {
                currentSdk.name
            }

        val requestedInstallPath = newSdk.homePath ?: tool.resolvedInstallPath
        return SdkStatus.NeedsUpdate(
            currentSdkVersion = displayVersion,
            requestedInstallPath = requestedInstallPath,
            tracksManagedPath = true,
            currentSdkPath = currentSdk.homePath,
        )
    }

    private fun sanitizeVersion(version: String?): String? {
        if (version == null) return null
        val removables = listOf("Azul Zulu", "Eclipse Temurin", "Oracle OpenJDK", "java version", "[\"]")
        return version
            .replace(Regex(removables.joinToString("|"), RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*-?\\s*(aarch64|x86_64|x64|amd64)"), "")
            .trim()
    }

    override fun applySdkConfiguration(
        tool: MiseDevTool,
        project: Project,
    ): ApplySdkResult = setProjectSdk(tool, project, useSdkLanguageLevel = true)

    override fun refreshManagedSdkConfiguration(
        tool: MiseDevTool,
        project: Project,
    ): ApplySdkResult = setProjectSdk(tool, project, useSdkLanguageLevel = false)

    private fun setProjectSdk(
        tool: MiseDevTool,
        project: Project,
        useSdkLanguageLevel: Boolean,
    ): ApplySdkResult = WriteAction.computeAndWait<ApplySdkResult, Throwable> {
        val projectJdkTable = ProjectJdkTable.getInstance()
        val home = tool.stableInstallPath()
        // Match the path representation that JavaSdk.createJdk stores, without following symlinks.
        val storedHome = FileUtil.toSystemIndependentName(home)
        val javaSdk = JavaSdk.getInstance()
        val preferredName = tool.jdkName()
        val preferred = projectJdkTable.findJdk(preferredName)

        // A legacy name can be shared by projects. Reuse it only for this same home.
        val name = if (preferred == null || preferred.usesHome(javaSdk, storedHome)) {
            preferredName
        } else {
            tool.disambiguatedJdkName(storedHome)
        }
        val existing = projectJdkTable.findJdk(name)
        val sdk = if (existing == null) {
            javaSdk.createJdk(name, home, false).also {
                configureJavadoc(it)
                projectJdkTable.addJdk(it)
            }
        } else {
            check(existing.usesHome(javaSdk, storedHome)) {
                "An SDK named '$name' already uses a different home"
            }
            configureJavadoc(existing)
            existing
        }

        if (useSdkLanguageLevel) {
            LanguageLevelProjectExtension.getInstance(project)?.default = true
        }
        ProjectRootManager.getInstance(project).projectSdk = sdk
        ApplySdkResult(
            sdkName = sdk.name,
            sdkVersion = sdk.versionString ?: tool.displayVersion,
            sdkPath = sdk.homePath ?: tool.resolvedInstallPath,
        )
    }

    /**
     * Adds the default Javadoc root to the SDK if available.
     * A write-lock is required so this must be called from [applySdkConfiguration] not [asJavaSdk]
     */
    private fun configureJavadoc(sdk: Sdk) {
        val sdkModificator = sdk.sdkModificator
        val javadocRootType = JavadocOrderRootType.getInstance()
        if (sdkModificator.getRoots(javadocRootType).isEmpty()) {
            JavaSdk.getInstance().getDefaultDocumentationUrl(sdk)?.also {
                sdkModificator.addRoot(it, javadocRootType)
                sdkModificator.commitChanges()
            }
        }
    }

    override fun <T : Configurable> getConfigurableClass(): KClass<out T>? = null

    private fun MiseDevTool.asJavaSdk(): Sdk {
        return JavaSdk.getInstance().createJdk(this.jdkName(), stableInstallPath(), false)
    }

    private fun MiseDevTool.jdkName(): String = "$displayVersion (mise)"

    private fun Sdk.usesHome(type: JavaSdk, storedHome: String): Boolean =
        sdkType == type && homePath?.let(FileUtil::toSystemIndependentName) == storedHome

    private fun MiseDevTool.disambiguatedJdkName(storedHome: String): String {
        val pathId = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(storedHome.toByteArray()))
        return "$resolvedVersion (mise ${pathId.take(12)})"
    }
}
