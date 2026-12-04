import java.net.URI

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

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
        // Publisher registration consists of public identifiers, never passwords or tokens. Reject
        // partial configuration and quotes/control characters before generating constants.
        val keys = listOf("Issuer", "ClientId", "Scope", "Origin")
        val cloud = keys.associateWith { providers.gradleProperty("wintodoCloud$it").orNull.orEmpty() }
        require(cloud.values.all { it.isEmpty() } || cloud.values.all { it.isNotBlank() }) {
            "Configure all four wintodoCloud registration properties together"
        }
        if (cloud.getValue("Issuer").isNotEmpty()) {
            require(cloud.getValue("ClientId").length <= 256 && cloud.getValue("Scope").length <= 512)
            for (key in listOf("Issuer","Origin")) {
                val endpoint = URI(cloud.getValue(key))
                require(endpoint.scheme == "https" && !endpoint.host.isNullOrEmpty() && endpoint.userInfo == null &&
                    endpoint.query == null && endpoint.fragment == null && (key != "Origin" || endpoint.path in setOf("","/"))) {
                    "wintodoCloud$key must be a trusted HTTPS URL; Origin has no path"
                }
            }
        }
        manifestPlaceholders["cloudSignInEnabled"] = cloud.getValue("Issuer").isNotEmpty().toString()
        for ((key,value) in cloud) {
            require(value.all { it.code in 33..126 && it !in "\"\\$" })
            buildConfigField("String","CLOUD_${key.uppercase()}","\"$value\"")
        }
    }

    sourceSets["main"].assets.directories.add(file("../licenses").path)

    buildTypes {
        debug {
            applicationIdSuffix = if (providers.gradleProperty("wintodoDeviceSyncGate").orNull == "true") ".syncgate" else ".debug"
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
