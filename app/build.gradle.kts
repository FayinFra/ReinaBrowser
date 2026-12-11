import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Firma release: keystore.properties y el .jks viven en la raíz del proyecto, fuera de git.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.astar.reina"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.astar.reina"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            // Solo ARM (casi todos los teléfonos): se omiten x86/x86_64 (−35 MB de libs de ML Kit).
            // El build debug conserva todas las ABI para poder usar el emulador.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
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
    sourceSets {
        // Textos y foto de «Acerca de»: src/personal (fuera de git) si existe; si no, los genéricos.
        // `-PaboutGeneric` fuerza los genéricos (APK para compartir sin la versión propia).
        val usePersonal = file("src/personal/res").exists() && !project.hasProperty("aboutGeneric")
        // Fondos de la pantalla de inicio: los genéricos siempre y, además, los personales si
        // existen (salvo con `-PaboutGeneric`). Un mismo nombre en las dos carpetas es un error.
        val personalBackgrounds = file("src/personal/assets/home_backgrounds")
        val genericBackgrounds = file("src/generic/assets/home_backgrounds")
        val usePersonalBackgrounds = personalBackgrounds.exists() && !project.hasProperty("aboutGeneric")
        if (usePersonalBackgrounds) {
            val repeated = personalBackgrounds.list().orEmpty().toSet()
                .intersect(genericBackgrounds.list().orEmpty().toSet())
            require(repeated.isEmpty()) {
                "Fondos con el mismo nombre en src/personal y src/generic: ${repeated.sorted()}"
            }
        }
        getByName("main") {
            res.srcDir(if (usePersonal) "src/personal/res" else "src/generic/res")
            assets.srcDir("src/generic/assets")
            if (usePersonalBackgrounds) assets.srcDir("src/personal/assets")
        }
    }
}

ksp {
    // Esquemas de Room versionados: permiten AutoMigration en fases posteriores.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.mlkit.translate)
    implementation(libs.mlkit.language.id)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.korean)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    // org.json real (el de android.jar es un stub en los tests JVM).
    testImplementation(libs.org.json)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
