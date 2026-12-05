# =============================================================================
# Nuvox — reglas de R8/ProGuard para el build de release
# =============================================================================

# Stack traces legibles sin exponer rutas del proyecto.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# -----------------------------------------------------------------------------
# Reflexión sobre YTMusicApi
#
# AppSettings.saveSessionSnapshot()/restoreSessionSnapshot() leen y escriben
# campos de YTMusicApi por NOMBRE con getDeclaredField() + Field.set(), y
# guardan esos nombres dentro de los snapshots de cuenta. Si R8 renombra o
# elimina campos/métodos, los snapshots dejan de restaurarse y la sesión se
# pierde. Podcastdetailscreen y SettingsScreen también buscan métodos por
# nombre con Class.getMethods().
# -----------------------------------------------------------------------------
-keep class com.marco.nuvox.data.YTMusicApi { *; }

# -----------------------------------------------------------------------------
# kotlinx.serialization
#
# LibraryBackup, playlists, favoritos y demás modelos @Serializable generan
# serializers y companions que se resuelven por reflexión.
# -----------------------------------------------------------------------------
-keepattributes *Annotation*, InnerClasses
-keep,includedescriptorclasses class com.marco.nuvox.**$$serializer { *; }
-keepclassmembers class com.marco.nuvox.** {
    *** Companion;
}
-keepclasseswithmembers class com.marco.nuvox.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# -----------------------------------------------------------------------------
# NewPipeExtractor
#
# La librería no publica reglas de consumer. Sus servicios se referencian de
# forma directa, pero algunas rutas (ServiceList / parsing de JSON) usan
# anotaciones y clases auxiliares en runtime. Mantener la API pública evita
# fallos difíciles de reproducir en release.
# -----------------------------------------------------------------------------
-keep public class org.schabi.newpipe.extractor.** {
    public protected *;
}
-keepclassmembers enum org.schabi.newpipe.extractor.** { *; }

# -----------------------------------------------------------------------------
# WorkManager
#
# MusicDownloadWorker se instancia por reflexión desde WorkManager. Las reglas
# de consumer de androidx.work ya cubren lo básico; esto lo hace explícito.
# -----------------------------------------------------------------------------
-keep class com.marco.nuvox.data.MusicDownloadWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}

# -----------------------------------------------------------------------------
# Dependencias opcionales de OkHttp/Conscrypt (no se usan en la app).
# -----------------------------------------------------------------------------
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Rhino (motor JS que usa NewPipeExtractor para descifrar firmas de YouTube)
# referencia java.beans, que no existe en Android. Esas rutas no se ejecutan
# en la app, pero R8 necesita permiso explícito para ignorarlas.
-dontwarn java.beans.**
-dontwarn javax.script.**

# Evitar que R8 renombre campos de Protobuf usados por reflexión en NewPipeExtractor
-keep class org.schabi.newpipe.extractor.services.youtube.protos.** { *; }
-keep class * extends com.google.protobuf.GeneratedMessageLite { *; }
