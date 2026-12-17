plugins {
    application
    alias(libs.plugins.kotlin.jvm)
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    sourceSets.main {
        kotlin.srcDirs("src", "../../../androidApp/src/main/kotlin")
        kotlin.include("**/HandoffGate.kt", "**/AndroidDavClient.kt", "**/DavMultiStatusXml.kt")
    }
}
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
dependencies {
    implementation("wintodo.fixture:shared")
    implementation(libs.okhttp.client)
    implementation(libs.okhttp.tls)
    implementation(libs.kotlinx.coroutines)
}
application {
    mainClass.set("com.univera.wintodo.HandoffGateKt")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}
