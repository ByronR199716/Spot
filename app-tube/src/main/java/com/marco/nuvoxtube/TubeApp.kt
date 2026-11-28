package com.marco.nuvoxtube

import android.app.Application
import android.content.Context
import com.marco.nuvox.data.OkHttpDownloaderImpl
import com.marco.nuvox.data.YTMusicApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class TubeApp : Application() {
    private val activePlayback = MutableStateFlow<TubePlayerController?>(null)
    internal val playback = activePlayback.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        if (NewPipe.getDownloader() == null) {
            NewPipe.init(OkHttpDownloaderImpl(OkHttpClient()), Localization("es", "AR"), ContentCountry("AR"))
        }
        YTMusicApi.sessionStorageFactory = { context -> TubeSessionStorage(context as Context) }
        YTMusicApi.restoreSession(this)
    }

    internal fun publishPlayback(controller: TubePlayerController?) {
        activePlayback.value = controller
    }
}
