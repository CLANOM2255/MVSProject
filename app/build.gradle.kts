plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.mvs.messenger"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.mvs.messenger"
        minSdk = 26          // required for java.time and java.util.Base64
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Server address.
        //
        // 127.0.0.1 is paired with "adb reverse tcp:8080 tcp:8080", which tunnels
        // the device port to the host port over the adb channel itself, bypassing
        // the emulator network stack, firewalls and proxies. The same setup works
        // unchanged on a physical device over USB.
        //
        // Without adb reverse, use "http://10.0.2.2:8080/" (emulator only).
        buildConfigField("String", "BASE_URL", "\"http://127.0.0.1:8080/\"")
        buildConfigField("String", "WS_URL", "\"ws://127.0.0.1:8080/ws\"")
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // UI
    implementation("androidx.appcompat:appcompat:1.7.0")
    // NotificationCompat, NotificationManagerCompat, ContextCompat
    implementation("androidx.core:core:1.13.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // 1.9.x provides the Photo Picker contract, which needs no storage permission
    implementation("androidx.activity:activity:1.9.3")

    // Architecture (MVVM)
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.8.7")
    implementation("androidx.lifecycle:lifecycle-livedata:2.8.7")

    // Networking: one OkHttp instance serves both REST and the WebSocket
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Keystore-backed storage for the JWT and the private key
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}

// Pin the source encoding explicitly: on Windows the compiler otherwise
// falls back to the system code page and mangles non-ASCII literals
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}
