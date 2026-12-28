package com.truesight.truesight

internal data class LinkResultCallbacks(
    val onShare: () -> Unit,
    val onCopy: () -> Unit,
    val onOpen: () -> Unit,
    val onShareOriginal: () -> Unit,
    val onReport: () -> Unit,
    val pageChoice: LinkedPageChoice? = null,
    val progress: ResolutionProgress? = null,
    val cancel: (() -> Unit)? = null,
    val retrying: Boolean = false,
    val onRetry: () -> Unit = {},
    val completedCheck: String? = null
)

internal data class OnlineRetry(val progress: ResolutionProgress?, val active: Boolean, val retry: () -> Unit, val choice: LinkedPageChoice? = null)
