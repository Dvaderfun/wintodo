pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../../../gradle/libs.versions.toml")) } }
}
rootProject.name = "android-caldav-handoff"
includeBuild("../../..") {
    dependencySubstitution { substitute(module("wintodo.fixture:shared")).using(project(":shared")) }
}
