package com.marco.nuvox.desktop

import java.io.File

internal fun configureBundledVlc() {
    if (!System.getProperty("os.name").startsWith("Windows", ignoreCase = true) ||
        !System.getProperty("jna.library.path").isNullOrBlank()
    ) return

    val resources = System.getProperty("compose.application.resources.dir")?.takeIf(String::isNotBlank) ?: return
    val vlc = File(resources, "vlc")
    if (vlc.resolve("libvlc.dll").isFile && vlc.resolve("libvlccore.dll").isFile && vlc.resolve("plugins").isDirectory) {
        // VLCJ's directory discovery also points VLC_PLUGIN_PATH at the matching plugins.
        System.setProperty("jna.library.path", vlc.absolutePath)
    }
}
