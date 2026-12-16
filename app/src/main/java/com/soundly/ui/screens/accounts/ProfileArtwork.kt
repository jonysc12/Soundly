package com.soundly.ui.screens.accounts

import java.net.URI

/** Changes only Google's size parameter, preserving crop and image format options. */
internal fun highResolutionProfileArtwork(model: Any?): Any? {
    if (model !is String) return model
    val host = runCatching { URI(model).host?.lowercase() }.getOrNull() ?: return model
    if (host != "googleusercontent.com" && !host.endsWith(".googleusercontent.com") &&
        host != "ggpht.com" && !host.endsWith(".ggpht.com")) return model
    return model
        .replace(Regex("=s\\d+(?=[-?&#]|$)"), "=s1024")
        .replace(Regex("=w\\d+-h\\d+(?=[-?&#]|$)"), "=w1024-h1024")
        .replace(Regex("/s\\d+(?=[-/])"), "/s1024")
        .replace(Regex("([?&]sz=)\\d+"), "\$1" + "1024")
}
