import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// 署名鍵の場所とパスワードは、リポジトリの外のファイルから読む。
// ファイルがなければ、debug は SDK が作るデバッグ用の鍵で署名し、release は署名しない。
val keystorePropertiesPath = providers.environmentVariable("SPOKEN_KEYSTORE_PROPERTIES")
    .orElse(providers.systemProperty("user.home").map { "$it/.config/spoken/keystore.properties" })
    .get()
val keystoreText = providers.fileContents(layout.projectDirectory.file(keystorePropertiesPath)).asText.orNull

android {
    namespace = "dev.paritto.spoken"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.paritto.spoken"
        minSdk = 34
        targetSdk = 37
        versionCode = 1
        versionName = "0.0.1"
    }

    val ownSigning = keystoreText?.let { text ->
        val props = Properties().apply { load(text.reader()) }
        signingConfigs.create("own") {
            storeFile = file(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    }

    buildTypes {
        // debug と release を同じ鍵で署名し、どちらからでも上書きで更新できるようにする
        debug {
            ownSigning?.let { signingConfig = it }
        }
        release {
            signingConfig = ownSigning
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver3)
}
