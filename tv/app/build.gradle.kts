import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Firebase sólo se enlaza si existe google-services.json (fuera del repo).
// Sin él la app compila igualmente y el toggle de informes es un no-op seguro.
val hasGoogleServices = file("google-services.json").exists()
if (hasGoogleServices) {
    apply(plugin = libs.plugins.gms.services.get().pluginId)
    apply(plugin = libs.plugins.firebase.crashlytics.get().pluginId)
}

// La clave de subida vive fuera del repo: ~/.iptv-keys/ (o keystore.properties
// en la raíz, heredado, también ignorado por git). Sin el fichero la release
// se compila sin firmar: sirve para smoke tests en CI.
val signingPropsFile = sequenceOf(
    rootProject.file("keystore.properties"),
    File(System.getProperty("user.home"), ".iptv-keys/keystore.properties"),
).firstOrNull { it.exists() }
val signingProps = Properties().apply {
    if (signingPropsFile != null) signingPropsFile.inputStream().use { load(it) }
}

android {
    namespace = "com.iptv.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.cosw1.mastv.tv"
        minSdk = 26
        targetSdk = 37
        versionCode = 7
        versionName = "2.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signingProps.isEmpty.not()) {
            create("release") {
                storeFile = rootProject.file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // ffmpeg-kit/media3-ffmpeg traen .so: los símbolos nativos se
            // empaquetan dentro del AAB y Play los usa para desofuscar
            // crashes/ANRs sin subir el zip de símbolos aparte.
            ndk { debugSymbolLevel = "FULL" }
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:network"))
    implementation(project(":core:storage"))
    implementation(project(":feature:source"))
    implementation(project(":feature:catalog"))
    implementation(project(":feature:series"))
    implementation(project(":feature:player"))
    implementation(project(":feature:cast"))
    implementation(project(":feature:epg"))
    implementation(project(":feature:tvlink"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)

    // La mini-barra "sonando ahora" de la shell de TV observa el Player de
    // PlaybackSession: media3-common no viaja transitivamente desde los
    // features (es `implementation` allí a propósito).
    implementation(libs.media3.common)

    implementation(libs.androidx.work)
    implementation(libs.androidx.hilt.work)
    // DownloadWorker descarga con el OkHttp compartido (timeouts UA/Referer).
    implementation(libs.okhttp)
    // Decodificador GIF: los paneles Xtream usan GIFs animados en logos de
    // canal; sin él Coil muestra el placeholder de error (caja vacía).
    implementation(libs.coil.gif)
    implementation(libs.coil)
    implementation(libs.coil.network.okhttp)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
}
