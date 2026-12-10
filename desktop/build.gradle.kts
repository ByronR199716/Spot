// Módulo :desktop — SpotMusic para PC (Compose Desktop + libmpv).
// Probar:        .\gradlew.bat :desktop:run
// Generar .exe:  .\gradlew.bat :desktop:createDistributable
//   -> desktop\build\compose\binaries\main\app\SpotMusic\SpotMusic.exe (incluye su propio Java)
// Generar .msi:  .\gradlew.bat :desktop:packageMsi   (requiere WiX Toolset 3.x)
//   -> desktop\build\compose\binaries\main\msi\SpotMusic-1.0.N.msi
// Preparar los recursos nativos con desktop\prepare-windows-runtime.ps1 antes de empaquetar.

import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

val windowsResources = layout.buildDirectory.dir("nuvox-native-resources")
// SpotMusic: el workflow pasa -PspotDesktopVersion=1.0.N (pc-build-N).
val desktopPackageVersion = providers.gradleProperty("spotDesktopVersion").orNull ?: "1.0.0"
version = desktopPackageVersion

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    sourceSets.named("main") {
        kotlin.srcDir("../shared-ui/src/main/kotlin")
    }
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

dependencies {
    testImplementation(libs.junit)
    implementation(project(":core"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")

    implementation("net.java.dev.jna:jna:5.15.0")
    implementation("net.java.dev.jna:jna-platform:5.15.0")

    // :core lo declara compileOnly (Android ya trae org.json); en PC hay que sumarlo.
    implementation("org.json:json:20240303")
    implementation("org.jsoup:jsoup:1.22.2")
    implementation("com.optimaize.languagedetector:language-detector:0.6")
}

compose.desktop {
    application {
        providers.gradleProperty("desktopJavaHome").orNull?.let { javaHome = it }
        jvmArgs += listOfNotNull(System.getProperty("nuvox.mpv.userAgent")?.let { "-Dnuvox.mpv.userAgent=$it" })
        jvmArgs += "-Dnuvox.desktop.version=$desktopPackageVersion"
        jvmArgs += "-Dfile.encoding=UTF-8"
        mainClass = "com.marco.nuvox.desktop.MainKt"

        nativeDistributions {
            // createDistributable no necesita nada extra. Msi requiere WiX Toolset 3.x.
            targetFormats(TargetFormat.Msi)
            packageName = "SpotMusic"
            // Subir en cada versión nueva (formato X.Y.Z) para que el MSI actualice.
            packageVersion = desktopPackageVersion
            description = "SpotMusic para PC"
            vendor = "SpotMusic"
            appResourcesRootDir.set(windowsResources)

            // Módulos de Java que NewPipe / OkHttp / DataStore / libmpv / Swing pueden necesitar.
            modules("java.sql", "java.naming", "jdk.unsupported", "java.logging", "java.desktop", "jdk.crypto.ec")

            windows {
                menu = true
                menuGroup = "SpotMusic"
                shortcut = true
                // Instala sin pedir permisos de administrador.
                perUserInstall = true
                installationPath = "Programs\\SpotMusic"
                // NO CAMBIAR NUNCA: es lo que permite que una versión nueva reemplace a la anterior.
                upgradeUuid = "617b77cb-d472-4878-9730-7964bee4b0be"
                iconFile.set(project.file("src/main/resources/spotmusic-icon.ico"))
            }
        }
    }
}

tasks.matching { it.name == "packageMsi" }.configureEach {
    notCompatibleWithConfigurationCache("jpackage no es compatible con configuration cache")
    doFirst {
        val resources = windowsResources.get().dir("windows-x64")
        // La traducción de letras (Apertium) es opcional; el reproductor (libmpv) no.
        check(resources.file("libmpv-2.dll").asFile.isFile &&
                resources.file("native-sources.txt").asFile.isFile
        ) { "Prepara los recursos x64 con desktop\\prepare-windows-runtime.ps1 antes de generar el MSI." }
    }
}

tasks.withType<Test>().configureEach {
    System.getProperty("nuvox.test.clip")?.let { systemProperty("nuvox.test.clip", it) }
    System.getProperty("nuvox.test.bundledApertium")?.let { systemProperty("nuvox.test.bundledApertium", it) }
}
