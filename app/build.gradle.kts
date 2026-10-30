plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.marco.nuvox"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.marco.nuvox"
        minSdk = 24
        targetSdk = 37
        versionCode = 28
        versionName = "2.9.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    // Módulo compartido (Kotlin/JVM puro) que también usará la versión de PC.
    implementation(project(":core"))

    implementation("androidx.browser:browser:1.10.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // collectAsStateWithLifecycle y LocalLifecycleOwner (ahorro de batería en segundo plano). Requiere 2.8.0+
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // --- LIBRERÍAS DE NUVOX ---
    // Navegación entre pantallas
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Media3 (El corazón del reproductor y audio en segundo plano)
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.media3:media3-common:1.11.1")

    // Coil (Para cargar las portadas de los álbumes rápido)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Palette (Extrae el color dominante de la carátula para el fondo del reproductor)
    implementation("androidx.palette:palette-ktx:1.1.0")

    // Iconos de Material Design (Play, Pausa, Siguiente, etc.)
    // Sin versión: la maneja el BOM de Compose.
    implementation("androidx.compose.material:material-icons-extended")
    // ---------------------------

    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.26.5")

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}