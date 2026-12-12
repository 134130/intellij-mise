package com.github.l34130.mise.core.setup

/** A refresh may only replace the exact path last applied for this request in this project. */
internal fun isManagedSdkSelection(
    selection: Array<String>?,
    request: List<String>?,
    currentPath: String?,
): Boolean {
    if (selection == null || request == null || currentPath.isNullOrBlank()) return false
    if (selection.size != request.size + 1 || selection.dropLast(1) != request) return false
    return selection.last().replace('\\', '/') == currentPath.replace('\\', '/')
}
