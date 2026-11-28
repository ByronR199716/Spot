package com.marco.nuvoxtube

import android.content.Intent

internal class TubeLinkRequest(val link: TubeLink?, val video: TubeVideo? = null)

internal fun Intent.toTubeLinkRequest(): TubeLinkRequest? {
    // Reading a malformed parcel must not prevent activity startup.
    val action = action
    if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND) return null
    return TubeLinkRequest(
        try {
            if (action == Intent.ACTION_VIEW) {
                parseTubeLink(dataString)
            } else {
                val mimeType = Intent.normalizeMimeType(type).orEmpty()
                if (mimeType == TUBE_SHARE_TEXT || mimeType == TUBE_SHARE_URI_LIST) {
                    sharedTubeLink(getCharSequenceExtra(Intent.EXTRA_TEXT), mimeType)
                        ?: parseTubeLink(dataString)
                        ?: clipData?.let { clip ->
                            (0 until clip.itemCount.coerceAtMost(8)).firstNotNullOfOrNull { index ->
                                val item = clip.getItemAt(index)
                                sharedTubeLink(item.text, mimeType) ?: parseTubeLink(item.uri?.toString())
                            }
                        }
                } else {
                    null
                }
            }
        } catch (_: RuntimeException) {
            null
        }
    )
}
