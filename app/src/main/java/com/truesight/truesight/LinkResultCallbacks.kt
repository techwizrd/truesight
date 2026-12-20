package com.truesight.truesight

internal data class LinkResultCallbacks(
    val onShare: () -> Unit,
    val onCopy: () -> Unit,
    val onOpen: () -> Unit,
    val onShareOriginal: () -> Unit,
    val onReport: () -> Unit
)
