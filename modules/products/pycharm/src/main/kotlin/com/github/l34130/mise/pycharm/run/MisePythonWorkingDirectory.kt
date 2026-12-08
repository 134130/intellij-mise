package com.github.l34130.mise.pycharm.run

import com.jetbrains.python.run.AbstractPythonRunConfiguration

internal fun AbstractPythonRunConfiguration<*>.miseWorkingDirectory(): String? {
    // Leave empty directories to MiseHelper's project fallback. For an explicit
    // directory, use the same macro expansion as the Python launcher.
    if (workingDirectory.isNullOrBlank()) return null
    return workingDirectorySafe
}
