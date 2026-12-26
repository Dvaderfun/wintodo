import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Only Debug packages may carry a publisher or a disposable test registration.
val cloudKeys = listOf("Issuer", "ClientId", "Scope", "Origin")
val debugCloud = cloudKeys.associateWith { providers.gradleProperty("wintodoCloud$it").orNull.orEmpty() }
val syncGate = providers.gradleProperty("wintodoDeviceSyncGate").orNull == "true"
val cloudConfigured = debugCloud.getValue("Issuer").isNotEmpty()
require(debugCloud.values.all { it.isEmpty() } || debugCloud.values.all { it.isNotBlank() }) {
    "Configure all four wintodoCloud registration properties together"
}
if (cloudConfigured) {
    require(debugCloud.getValue("ClientId").length <= 256 && debugCloud.getValue("Scope").length <= 512)
    for (key in listOf("Issuer", "Origin")) {
        val endpoint = URI(debugCloud.getValue(key))
        require(endpoint.scheme == "https" && !endpoint.host.isNullOrEmpty() && endpoint.userInfo == null &&
            endpoint.query == null && endpoint.fragment == null && (key != "Origin" || endpoint.path in setOf("", "/"))) {
            "wintodoCloud$key must be a trusted HTTPS URL; Origin has no path"
        }
    }
    if (!syncGate) {
        require(debugCloud == mapOf("Issuer" to "https://wintodo.univera.app", "Origin" to "https://wintodo.univera.app",
            "ClientId" to "wintodo-production-android", "Scope" to "CloudSync.Access")) {
            "The Android DEV identity requires the production Cloud registration. Use the isolated sync gate for fixtures."
        }
    }
}
require(debugCloud.values.all { value -> value.all { it.code in 33..126 && it !in "\"\\$" } })

android {
    namespace = "com.univera.wintodo"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "com.univera.wintodo"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["cloudSignInEnabled"] = "false"
        for (key in cloudKeys) {
            buildConfigField("String", "CLOUD_${key.uppercase()}", "\"\"")
        }
    }

    sourceSets["main"].assets.directories.add(file("../licenses").path)

    buildTypes {
        debug {
            applicationIdSuffix = when {
                syncGate -> ".syncgate"
                cloudConfigured -> ".debug" // Existing installed private DEV package.
                else -> ".local" // Unconfigured builds must not replace the DEV package.
            }
            manifestPlaceholders["cloudSignInEnabled"] = cloudConfigured.toString()
            for ((key, value) in debugCloud) {
                buildConfigField("String", "CLOUD_${key.uppercase()}", "\"$value\"")
            }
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
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.okhttp.client)
    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.navigation3.ui)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.okhttp.tls)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.androidx.compose.test.manifest)
}
