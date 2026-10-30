// Módulo :desktop — Nuvox para PC (Compose Desktop + VLCJ).
// Probar:        .\gradlew.bat :desktop:run
// Generar .exe:  .\gradlew.bat :desktop:createDistributable
//   -> desktop\build\compose\binaries\main\app\Nuvox\Nuvox.exe (incluye su propio Java)
// Generar .msi:  .\gradlew.bat :desktop:packageMsi   (requiere WiX Toolset 3.x)
//   -> desktop\build\compose\binaries\main\msi\Nuvox-1.0.0.msi
// Para que suene audio hace falta VLC instalado en la PC:  winget install VideoLAN.VLC

import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    implementation(project(":core"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")

    // Reproductor de audio (usa el VLC instalado en la PC).
    implementation("uk.co.caprica:vlcj:4.8.3")

    // :core lo declara compileOnly (Android ya trae org.json); en PC hay que sumarlo.
    implementation("org.json:json:20240303")
}

compose.desktop {
    application {
        mainClass = "com.marco.nuvox.desktop.MainKt"

        nativeDistributions {
            // createDistributable no necesita nada extra. Msi requiere WiX Toolset 3.x.
            targetFormats(TargetFormat.Msi)
            packageName = "Nuvox"
            // Subir en cada versión nueva (formato X.Y.Z) para que el MSI actualice.
            packageVersion = "1.2.0"
            description = "Nuvox para PC"

            // Módulos de Java que NewPipe / OkHttp / DataStore / VLCJ / Swing pueden necesitar.
            modules("java.sql", "java.naming", "jdk.unsupported", "java.logging", "java.desktop")

            windows {
                menu = true
                menuGroup = "Nuvox"
                shortcut = true
                // Instala sin pedir permisos de administrador.
                perUserInstall = true
                // NO CAMBIAR NUNCA: es lo que permite que una versión nueva reemplace a la anterior.
                upgradeUuid = "3f2b8a52-6c1e-4d7a-9b44-1a7e5c0d9f21"
                iconFile.set(project.file("src/main/resources/nuvox-icon.ico"))
            }
        }
    }
}
