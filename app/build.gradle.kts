plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "app.resonance"
    compileSdk = 36
    ndkVersion = "27.3.13750724"
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    defaultConfig {
        applicationId = "app.resonance"
        minSdk = 29
        targetSdk = 36
        ndk {
            abiFilters += if (providers.gradleProperty("arm64Only").orNull == "true")
                listOf("arm64-v8a") else listOf("arm64-v8a","x86_64","armeabi-v7a")
        }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_static","-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON") } }
        versionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 7
        versionName = providers.gradleProperty("versionName").orNull ?: "0.0.7"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets.getByName("androidTest").assets.srcDir("schemas")
    buildFeatures { compose = true; buildConfig = true }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"),"proguard-rules.pro")
    }
    System.getenv("RESONANCE_KEYSTORE")?.let { path ->
        signingConfigs.create("production") {
            storeFile = file(path)
            storePassword = System.getenv("RESONANCE_STORE_PASSWORD")
            keyAlias = System.getenv("RESONANCE_KEY_ALIAS")
            keyPassword = System.getenv("RESONANCE_KEY_PASSWORD")
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("production")
    }
    packaging { resources.excludes += setOf("META-INF/INDEX.LIST","META-INF/DEPENDENCIES") }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    debugImplementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.media3:media3-exoplayer:1.7.1")
    implementation("androidx.media3:media3-session:1.7.1")
    if (providers.gradleProperty("withFfmpeg").orNull == "true") {
        implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.6.1+2")
    }
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
