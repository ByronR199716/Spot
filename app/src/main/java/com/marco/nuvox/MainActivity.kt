package com.marco.nuvox

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.marco.nuvox.data.AppSettings
import com.marco.nuvox.data.OkHttpDownloaderImpl
import com.marco.nuvox.data.YTMusicApi
import com.marco.nuvox.player.PlaybackQueue
import com.marco.nuvox.player.rememberMediaController
import com.marco.nuvox.ui.MainScreen
import com.marco.nuvox.ui.NuvoxOnboardingOverlay
import com.marco.nuvox.ui.theme.NuvoxTheme
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class MainActivity : ComponentActivity() {
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Forzar orientación vertical estricta para evitar rotaciones o deformaciones no deseadas
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

        // Ajustes de la app (SharedPreferences). Va primero para que todo lo
        // demás pueda leerlos. Es idempotente: el servicio de reproducción
        // también lo llama por si arranca sin pasar por la Activity.
        AppSettings.init(this)

        if (NewPipe.getDownloader() == null) {
            NewPipe.init(
                OkHttpDownloaderImpl(OkHttpClient()),
                Localization("es", "AR"),
                ContentCountry("AR")
            )
        }

        // Inicializa la cola de reproducción con el contexto de la app
        PlaybackQueue.init(this)

        // Restaura la sesión de Google y sincroniza el perfil activo de múltiples cuentas
        YTMusicApi.restoreSession(this)
        AppSettings.syncAccountsState(this)

        setContent {
            NuvoxTheme {
                val controllerState = rememberMediaController()
                val controller = controllerState.value
                val coroutineScope = rememberCoroutineScope()

                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        MainScreen(
                            controller = controller,
                            onSongClick = { songs, index ->
                                if (controller != null) {
                                    PlaybackQueue.playFrom(songs, index, controller, coroutineScope)
                                }
                            }
                        )

                        // Guía interactiva paso a paso (aparece la primera vez o al repetirla desde Cuenta)
                        NuvoxOnboardingOverlay()
                    }
                }
            }
        }
    }
}