plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.hayday.aifarmer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hayday.aifarmer"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
    }

    val stableKeystorePath = System.getenv("HAYDAY_KEYSTORE_PATH")
    val stableKeystorePassword = System.getenv("HAYDAY_KEYSTORE_PASSWORD")
    val stableKeyAlias = System.getenv("HAYDAY_KEY_ALIAS")
    val stableKeyPassword = System.getenv("HAYDAY_KEY_PASSWORD")

    signingConfigs {
        if (!stableKeystorePath.isNullOrBlank() &&
            !stableKeystorePassword.isNullOrBlank() &&
            !stableKeyAlias.isNullOrBlank() &&
            !stableKeyPassword.isNullOrBlank()
        ) {
            create("stable") {
                storeFile = file(stableKeystorePath)
                storePassword = stableKeystorePassword
                keyAlias = stableKeyAlias
                keyPassword = stableKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            if (!stableKeystorePath.isNullOrBlank() &&
                !stableKeystorePassword.isNullOrBlank() &&
                !stableKeyAlias.isNullOrBlank() &&
                !stableKeyPassword.isNullOrBlank()
            ) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
        release {
            isMinifyEnabled = false
            if (!stableKeystorePath.isNullOrBlank() &&
                !stableKeystorePassword.isNullOrBlank() &&
                !stableKeyAlias.isNullOrBlank() &&
                !stableKeyPassword.isNullOrBlank()
            ) {
                signingConfig = signingConfigs.getByName("stable")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

}

dependencies {
    implementation("org.tensorflow:tensorflow-lite:2.16.1")
    testImplementation("junit:junit:4.13.2")
}
