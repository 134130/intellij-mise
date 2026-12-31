package com.github.l34130.mise.core.setup

import com.github.l34130.mise.core.MiseCoroutineService
import com.github.l34130.mise.core.MiseConfigFileResolver
import com.github.l34130.mise.core.MiseTomlFileListener
import com.github.l34130.mise.core.cache.MiseCacheService
import com.github.l34130.mise.core.cache.MiseProjectEvent
import com.github.l34130.mise.core.cache.MiseProjectEventListener
import com.github.l34130.mise.core.command.MiseCommandLineHelper
import com.github.l34130.mise.core.command.MiseCommandLineNotFoundException
import com.github.l34130.mise.core.command.MiseDevTool
import com.github.l34130.mise.core.command.MiseDevToolName
import com.github.l34130.mise.core.notification.MiseNotificationService
import com.github.l34130.mise.core.notification.MiseNotificationServiceUtils
import com.github.l34130.mise.core.setting.MiseProjectSettings
import com.github.l34130.mise.core.util.TerminalUtils
import com.github.l34130.mise.core.util.guessMiseProjectPath
import com.intellij.ide.util.PropertiesComponent
import com.intellij.notification.NotificationAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.components.service
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.progress.currentThreadCoroutineScope
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.LocalFileSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.KClass

abstract class AbstractProjectSdkSetup :
    DumbAwareAction(),
    ProjectActivity,
    DumbAware {
    final override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        // Stable since 2025.2 https://github.com/JetBrains/intellij-community/commit/a498525e60e27a92d67c803569037e33cdfc2ce1
        @Suppress("UnstableApiUsage")
        currentThreadCoroutineScope().launch {
            runSdkConfigurationCheck(project, isUserInteraction = true, forceRefresh = true)
        }
    }

    override suspend fun execute(project: Project) {
        registerAutomaticRefresh(project)
        runSdkConfigurationCheck(project, isUserInteraction = false, forceRefresh = false)
    }

    abstract fun getDevToolName(project: Project): MiseDevToolName?

    protected abstract fun checkSdkStatus(
        tool: MiseDevTool,
        project: Project,
    ): SdkStatus

    protected abstract fun applySdkConfiguration(
        tool: MiseDevTool,
        project: Project,
    ): ApplySdkResult

    /** Refresh an SDK already managed by the plugin without changing unrelated project preferences. */
    protected open fun refreshManagedSdkConfiguration(
        tool: MiseDevTool,
        project: Project,
    ): ApplySdkResult = applySdkConfiguration(tool, project)

    abstract fun <T : Configurable> getConfigurableClass(): KClass<out T>?

    protected open suspend fun runSdkConfigurationCheck(
        project: Project,
        isUserInteraction: Boolean,
        forceRefresh: Boolean,
    ) {
        configureSdk(project, isUserInteraction, forceRefresh)
    }

    private fun registerAutomaticRefresh(project: Project) {
        project.service<MiseTomlFileListener>()

        val registrationKey = refreshRegistrationKey()
        if (project.getUserData(registrationKey) == true) return
        project.putUserData(registrationKey, true)

        MiseProjectEventListener.subscribe(project, project) { event ->
            if (event.kind in AUTOMATIC_REFRESH_EVENTS) {
                project.service<MiseCoroutineService>().scope.launch(Dispatchers.IO) {
                    if (project.isDisposed) return@launch
                    runSdkConfigurationCheck(project, isUserInteraction = false, forceRefresh = true)
                }
            }
        }
    }

    @Suppress("ktlint:max-line-length")
    private suspend fun configureSdk(
        project: Project,
        isUserInteraction: Boolean,
        forceRefresh: Boolean,
    ) = withContext(Dispatchers.IO) {
            if (forceRefresh) {
                project.service<MiseCacheService>().invalidateAllCommands()
            }
            val devToolName = getDevToolName(project)
            val miseNotificationService = project.service<MiseNotificationService>()
            if (devToolName == null) {
                if (isUserInteraction) {
                    miseNotificationService.warn(
                        "Cannot select a dev tool unambiguously",
                        "Select a project tool in IDE settings or keep a single matching tool in your Mise configuration",
                    )
                }
                return@withContext
            }

            val configEnvironment = project.service<MiseProjectSettings>().state.miseConfigEnvironment

            // Skip automatic SDK configuration if the project doesn't have mise config files
            // or if the specific tool is not configured in mise
            if (!isUserInteraction && !hasToolConfigured(project, configEnvironment, devToolName, forceRefresh)) {
                return@withContext
            }
            val toolsResult =
                MiseCommandLineHelper.getDevTools(project = project, workDir = project.guessMiseProjectPath(), configEnvironment = configEnvironment)
            val tools =
                toolsResult.fold(
                    onSuccess = { tools -> tools[devToolName] },
                    onFailure = {
                        if (it !is MiseCommandLineNotFoundException) {
                            MiseNotificationServiceUtils.notifyException("Failed to load dev tools", it, project)
                        }
                        emptyList()
                    },
                )

            if (tools.isNullOrEmpty() || tools.size > 1) {
                if (!isUserInteraction) return@withContext

                val noOrMultiple =
                    if (tools.isNullOrEmpty()) {
                        "No"
                    } else {
                        "Multiple"
                    }

                miseNotificationService.warn(
                    "$noOrMultiple dev tools configuration for ${devToolName.canonicalName()} found",
                    "Check your Mise configuration or configure it manually",
                ) {
                    NotificationAction.createSimple("Configure") {
                        val configurableClass = getConfigurableClass<Configurable>()
                        if (configurableClass != null) {
                            ShowSettingsUtil.getInstance().showSettingsDialog(project, configurableClass.javaObjectType)
                        } else {
                            ShowSettingsUtil.getInstance().showSettingsDialog(project)
                        }
                    }
                }

                return@withContext
            }

            val tool = tools.first()

            if (!tool.installed) {
                miseNotificationService.warn(
                    "$devToolName@${tool.displayVersionWithResolved} is not installed",
                    "Run `mise install` command to install the tool",
                ) {
                    NotificationAction.createSimple("Run `mise install`") {
                        TerminalUtils.executeCommand(
                            project = project,
                            command = "mise install",
                            tabName = "mise install",
                        )
                    }
                }
                return@withContext
            }

            try {
                when (val status = checkSdkStatus(tool, project)) {
                    is SdkStatus.NeedsUpdate -> {
                        val target = tool.displayVersionWithResolved
                        val managedRequest = tool.requestedVersion?.takeIf { it.isNotBlank() }?.let {
                            listOf(devToolName.value, configEnvironment.orEmpty(), tool.source?.absolutePath.orEmpty(), it)
                        }
                        val properties = PropertiesComponent.getInstance(project)
                        val managedKey = "mise.sdk.managed.${this@AbstractProjectSdkSetup.javaClass.name}"
                        val managedSelection = if (status.tracksManagedPath) properties.getValues(managedKey) else null
                        val title =
                            if (status.currentSdkVersion == null) {
                                "${devToolName.canonicalName()} Not Configured"
                            } else {
                                "${devToolName.canonicalName()} Version Mismatch"
                            }

                        val description =
                            if (status.currentSdkVersion == null) {
                                "Configure as '${devToolName.value}@${tool.version}'"
                            } else {
                                buildString {
                                    append("Project: ${status.currentSdkVersion} <br/>")
                                    append("Mise: <b>${tool.displayVersionWithResolved}</b>")
                                }
                            }

                        val applyAction = { automaticRefresh: Boolean ->
                            val applied = if (automaticRefresh) {
                                refreshManagedSdkConfiguration(tool, project)
                            } else {
                                applySdkConfiguration(tool, project)
                            }
                            if (managedRequest != null && status.tracksManagedPath) {
                                properties.setValues(managedKey, (managedRequest + applied.sdkPath).toTypedArray())
                            }
                            miseNotificationService.info(
                                "${devToolName.canonicalName()} is configured to $target",
                                ""
                            )
                        }

                        // Re-resolve the project's own selected version; only auto-update a path we set.
                        val managedUpdate = isManagedSdkSelection(managedSelection, managedRequest, status.currentSdkPath)
                        if (managedSelection != null && !managedUpdate) {
                            properties.unsetValue(managedKey)
                        }
                        val shouldAutoApply = isUserInteraction || status.currentSdkVersion == null || managedUpdate

                        if (shouldAutoApply) {
                            applyAction(managedUpdate && !isUserInteraction)
                        } else {
                            // For version mismatches on startup, show notification to avoid
                            // unexpectedly changing existing configuration
                            miseNotificationService.info(title, description) {
                                NotificationAction.createSimpleExpiring(
                                    "Sync to $target",
                                    { applyAction(false) },
                                )
                            }
                        }
                    }
                    SdkStatus.UpToDate -> {
                        if (!isUserInteraction) return@withContext

                        miseNotificationService.info(
                            "${devToolName.canonicalName()} is up to date",
                            "Currently using ${devToolName.value}@${tool.displayVersionWithResolved}",
                        )
                    }
                }
            } catch (e: Throwable) {
                miseNotificationService.error(
                    "Failed to set ${devToolName.canonicalName()} to ${devToolName.value}@${tool.displayVersionWithResolved}",
                    e.message ?: e.javaClass.simpleName,
                )
            }
    }

    private suspend fun hasToolConfigured(
        project: Project,
        configEnvironment: String?,
        devToolName: MiseDevToolName,
        forceRefresh: Boolean,
    ): Boolean {
        val basePath = project.guessMiseProjectPath()
        val baseDir = LocalFileSystem.getInstance().findFileByPath(basePath)
            ?: return false

        // First check if any mise-tracked config inputs exist
        val trackedFiles = project.service<MiseConfigFileResolver>()
            .resolveTrackedFiles(baseDir, refresh = forceRefresh, configEnvironment = configEnvironment)
        if (trackedFiles.trackedInputs.isEmpty()) return false

        // Then check if the specific tool is configured in mise
        val toolsResult = MiseCommandLineHelper.getDevTools(
            project = project,
            workDir = basePath,
            configEnvironment = configEnvironment,
        )

        return toolsResult.fold(
            onSuccess = { tools -> !tools[devToolName].isNullOrEmpty() },
            onFailure = { false },
        )
    }

    protected fun getToolBinPath(project: Project, devToolName: String? = getDevToolName(project)?.value): Result<String> {
        if (devToolName == null) return Result.failure(IllegalStateException("Cannot select a dev tool unambiguously"))
        val settings = project.service<MiseProjectSettings>().state
        val configEnvironment = settings.miseConfigEnvironment
        return MiseCommandLineHelper.getBinPath(devToolName, project, project.guessMiseProjectPath(), configEnvironment)
    }

    protected sealed interface SdkStatus {
        data class NeedsUpdate(
            val currentSdkVersion: String?,
            val requestedInstallPath: String,
            val tracksManagedPath: Boolean = false,
            val currentSdkPath: String? = null,
        ) : SdkStatus

        object UpToDate : SdkStatus
    }

    protected data class ApplySdkResult(
        val sdkName: String,
        val sdkVersion: String,
        val sdkPath: String,
    )

    private fun refreshRegistrationKey(): Key<Boolean> =
        automaticRefreshRegistrationKeys.computeIfAbsent(javaClass.name) { className ->
            Key.create("mise.sdk.setup.refresh.registered.$className")
        }

    private companion object {
        val AUTOMATIC_REFRESH_EVENTS =
            setOf(
                MiseProjectEvent.Kind.TOML_CHANGED,
                MiseProjectEvent.Kind.SETTINGS_CHANGED,
                MiseProjectEvent.Kind.EXECUTABLE_CHANGED,
            )
        val automaticRefreshRegistrationKeys = ConcurrentHashMap<String, Key<Boolean>>()
    }
}
