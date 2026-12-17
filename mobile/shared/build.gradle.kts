import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.gradle.api.tasks.testing.Test

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.multiplatform.library)
}

kotlin {
    android {
        namespace = "com.univera.wintodo.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        withHostTestBuilder {}
    }

    // Runs the real SQLite file/reopen tests on development machines and CI.
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    iosArm64()
    iosSimulatorArm64()
    targets.withType<KotlinNativeTarget>().configureEach {
        binaries.framework {
            baseName = "WintodoShared"
            isStatic = true
        }
    }

    sourceSets.commonMain.dependencies {
        implementation(libs.androidx.sqlite.bundled)
        implementation(libs.kotlinx.coroutines)
        implementation(libs.kotlinx.datetime)
    }
    sourceSets.jvmTest.dependencies { implementation(libs.kotlinx.serialization.json) }
    sourceSets.commonTest.dependencies {
        implementation(kotlin("test"))
    }
}

// File-backed JVM tests use AndroidX's SQLite JNI library on the test classpath.
tasks.named<Test>("jvmTest") {
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    val repo = rootProject.projectDir.parentFile
    inputs.file(repo.resolve("contracts/cases/rename-with-step.json"))
    inputs.dir(repo.resolve("tests/fixtures/ical"))
    systemProperty("wintodo.contract.root", repo.path)
}

// Optional host benchmark; not a timing gate in CI or an Android frame measurement.
tasks.register<JavaExec>("measureBoardCounts") {
    dependsOn("jvmTestClasses")
    classpath = tasks.named<Test>("jvmTest").get().classpath
    mainClass.set("com.univera.wintodo.shared.BoardCountMeasurementKt")
}
