plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "app.helio"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.helio.aeon"
        minSdk = 28; targetSdk = 35; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 100 + (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0)
        versionName = "0.1+" + (System.getenv("GITHUB_SHA")?.take(7) ?: "local")
        // aeon-debug.keystore is committed at the repo root, so every build carries the same key and
        // a new APK installs over the last one. A keystore generated fresh per run gives each APK a
        // different signature, and Android refuses that update with "You cannot install the app".
        buildConfigField("String", "COMMIT", "\"" + (System.getenv("GITHUB_SHA")?.take(7) ?: "local") + "\"")
    }
    // CI emulator only: -PciSeed adds write permissions so the test can seed Health Connect. Never in the APK you install.
    if (project.hasProperty("ciSeed")) sourceSets.getByName("debug").manifest.srcFile("src/ci/AndroidManifest.xml")
    buildFeatures { compose = true; buildConfig = true }
    signingConfigs {
        getByName("debug") {
            storeFile = rootProject.file("aeon-debug.keystore"); storePassword = "aeonaeon"; keyAlias = "aeon"; keyPassword = "aeonaeon"
            // v1 alongside v2/v3: a device installer that only looks for the JAR signature still finds one.
            enableV1Signing = true; enableV2Signing = true; enableV3Signing = true
        }
    }
    buildTypes {
        // The APK Parth installs. Same code and the same committed key as the debug build, so it
        // installs over the last one, but not debuggable: Android 16/17 and some OEM installers
        // refuse a debuggable APK opened from storage with the generic "You cannot install the app
        // on your device", which is exactly what build-a07b7db hit on his phone.
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.health.connect:connect-client:1.1.0-alpha10")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.glance:glance-appwidget:1.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}
