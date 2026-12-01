plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "fr.jmd.alertline"
    compileSdk = 34

    defaultConfig {
        applicationId = "fr.jmd.alertline"
        minSdk = 26
        targetSdk = 34
        // numéro de fabrication = numéro de la fabrication GitHub (sert à la mise à jour automatique)
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
        versionCode = maxOf(2, build)
        versionName = "1.9"
        buildConfigField("int", "BUILD_NUMBER", "$build")
    }

    buildFeatures { buildConfig = true }

    // Clé de signature FIXE (fournie par GitHub, jamais dans le dépôt) : sans elle, une mise à jour
    // ne s'installe pas par-dessus la version précédente.
    signingConfigs {
        create("fixe") {
            val ks = System.getenv("ALERTLINE_KEYSTORE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("ALERTLINE_STORE_PASS")
                keyAlias = System.getenv("ALERTLINE_KEY_ALIAS")
                keyPassword = System.getenv("ALERTLINE_KEY_PASS")
            }
        }
    }

    buildTypes {
        debug {
            if (System.getenv("ALERTLINE_KEYSTORE") != null) signingConfig = signingConfigs.getByName("fixe")
        }
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
