import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Módulo :core — Kotlin/JVM puro (sin Android). Lo usan la app Android (:app)
// y, más adelante, la versión de escritorio (:desktop).
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

// Mismo nivel de Java que :app (11), para que la app pueda usar estas clases.
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")

    implementation("org.jsoup:jsoup:1.22.2")
    // `api`: lo que :core expone y :app / :desktop también ven.
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    api("com.squareup.okhttp3:okhttp:4.12.0")
    api("androidx.datastore:datastore-preferences-core:1.1.1")
    api("com.github.teamnewpipe:NewPipeExtractor:v0.26.5")

    // org.json: Android ya lo trae incluido, así que acá solo se usa para
    // compilar (compileOnly). La versión de PC la suma como `implementation`.
    compileOnly("org.json:json:20240303")
}
