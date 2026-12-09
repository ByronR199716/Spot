// Módulo :desktop — Nuvox para PC (Compose Desktop + libmpv).
// Probar:        .\gradlew.bat :desktop:run
// Generar .exe:  .\gradlew.bat :desktop:createDistributable
//   -> desktop\build\compose\binaries\main\app\Nuvox\Nuvox.exe (incluye su propio Java)
// Generar .msi:  .\gradlew.bat :desktop:packageMsi   (requiere WiX Toolset 3.x)
//   -> desktop\build\compose\binaries\main\msi\Nuvox-2.1.0.msi
// Preparar los recursos nativos con desktop\prepare-windows-runtime.ps1 antes de empaquetar.

import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

val windowsResources = layout.buildDirectory.dir("nuvox-native-resources")
val desktopPackageVersion = "2.1.0"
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
            packageName = "Nuvox"
            // Subir en cada versión nueva (formato X.Y.Z) para que el MSI actualice.
            packageVersion = desktopPackageVersion
            description = "Nuvox para PC"
            appResourcesRootDir.set(windowsResources)

            // Módulos de Java que NewPipe / OkHttp / DataStore / libmpv / Swing pueden necesitar.
            modules("java.sql", "java.naming", "jdk.unsupported", "java.logging", "java.desktop", "jdk.crypto.ec")

            windows {
                menu = true
                menuGroup = "Nuvox"
                shortcut = true
                // Instala sin pedir permisos de administrador.
                perUserInstall = true
                installationPath = "Programs\\Nuvox"
                // NO CAMBIAR NUNCA: es lo que permite que una versión nueva reemplace a la anterior.
                upgradeUuid = "3f2b8a52-6c1e-4d7a-9b44-1a7e5c0d9f21"
                iconFile.set(project.file("src/main/resources/nuvox-icon.ico"))
            }
        }
    }
}

tasks.matching { it.name == "packageMsi" }.configureEach {
    notCompatibleWithConfigurationCache("jpackage no es compatible con configuration cache")
    doFirst {
        val resources = windowsResources.get().dir("windows-x64")
        val apertium = resources.dir("apertium")
        check(resources.file("libmpv-2.dll").asFile.isFile &&
                apertium.file("bin/apertium-transfer.exe").asFile.isFile &&
                resources.file("native-sources.txt").asFile.isFile
        ) { "Prepará los recursos x64 con desktop\\prepare-windows-runtime.ps1 antes de generar el MSI." }
        for (mode in listOf("eng-spa", "spa-eng")) {
            check(apertium.file("share/apertium/modes/$mode.mode").asFile.isFile &&
                apertium.file("share/apertium/apertium-eng-spa/$mode.automorf.bin").asFile.isFile &&
                apertium.file("share/apertium/apertium-eng-spa/$mode.autogen.bin").asFile.isFile
            ) { "Faltan los datos de Apertium para $mode. Volvé a ejecutar desktop\\prepare-windows-runtime.ps1." }
        }
    }
}

tasks.withType<Test>().configureEach {
    System.getProperty("nuvox.test.clip")?.let { systemProperty("nuvox.test.clip", it) }
    System.getProperty("nuvox.test.bundledApertium")?.let { systemProperty("nuvox.test.bundledApertium", it) }
}
