import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.boyamakitabim.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.boyamakitabim.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 26
        versionName = "1.9.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "ON_DEVICE", "false")
        buildConfigField("boolean", "LOCAL_SERVER", "false")
    }

    flavorDimensions += "conversion"
    productFlavors {
        create("offline") {
            dimension = "conversion"
            isDefault = true
            buildConfigField("boolean", "ON_DEVICE", "true")
            buildConfigField("boolean", "DEMO_MODE", "false")
            providers.gradleProperty("targetAbi").orNull?.let { ndk.abiFilters += it }
        }
        create("demo") {
            dimension = "conversion"
            applicationIdSuffix = ".demo"
            versionNameSuffix = "-demo"
            buildConfigField("boolean", "DEMO_MODE", "true")
        }
        create("live") {
            dimension = "conversion"
            buildConfigField("boolean", "DEMO_MODE", "false")
            providers.gradleProperty("targetAbi").orNull?.let { ndk.abiFilters += it }
            // Pairing data written by the server installer; a custom HTTPS server uses the system trust store.
            val paired = Properties().apply {
                rootProject.file(providers.gradleProperty("connection").orNull ?: "server/connection.properties")
                    .takeIf { it.isFile }?.inputStream()?.use(::load)
            }
            val custom = providers.gradleProperty("CARTOON_SERVER_URL")
                .orElse(providers.environmentVariable("CARTOON_SERVER_URL")).orNull
            fun pairing(name: String) = if (custom == null) paired.getProperty(name, "") else ""
            // Only a server on the home network is paired with a LAN address.
            buildConfigField("boolean", "LOCAL_SERVER", "${pairing("fallbackIp").isNotEmpty()}")
            buildConfigField("String", "CARTOON_SERVER_URL", "\"${custom ?: pairing("endpoint")}\"")
            buildConfigField("String", "SERVER_CA", "\"${pairing("publicCa")}\"")
            buildConfigField("String", "SERVER_LAN_IP", "\"${pairing("fallbackIp")}\"")
            buildConfigField("String", "SERVER_TOKEN", "\"${pairing("token")}\"")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources.noCompress += "tflite"
    testOptions.unitTests.isIncludeAndroidResources = true
    sourceSets.maybeCreate("androidTestOffline").assets.srcDir(rootProject.file("server/tests/fixtures"))
    // The offline and demo apps exercise the live HTTP client contracts only in JVM tests.
    listOf("testOffline", "testDemo").forEach {
        sourceSets.getByName(it).kotlin.srcDir("src/live/java/com/boyamakitabim/app/conversion/http")
    }
    if (providers.gradleProperty("personalReleaseTest").orNull == "true") {
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("debug")
        testBuildType = "release"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    "offlineImplementation"("org.opencv:opencv:5.1.0")
    "offlineImplementation"("com.google.ai.edge.litert:litert:1.4.2")
    "offlineImplementation"("com.google.ai.edge.litert:litert-gpu:1.4.2")
    "offlineImplementation"("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    val composeBom = platform("androidx.compose:compose-bom:2026.01.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    val cameraX = "1.7.0"
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    implementation("androidx.exifinterface:exifinterface:1.4.2")
    val okHttp = "5.5.1"
    "liveImplementation"("com.squareup.okhttp3:okhttp:$okHttp")
    testImplementation("com.squareup.okhttp3:okhttp:$okHttp")

    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("com.squareup.okhttp3:mockwebserver3:$okHttp")
    testImplementation("com.squareup.okhttp3:okhttp-tls:$okHttp")
}
