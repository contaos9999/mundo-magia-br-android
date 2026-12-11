pluginManagement {
    repositories {
        // KSP is published to Central. Resolve its exact implementation, not a portal mirror marker.
        maven { name = "KspCentralMirror"; url = uri("https://maven-central.storage-download.googleapis.com/maven2/"); content { includeGroup("com.google.devtools.ksp") } }
        maven { name = "CentralMirror"; url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        google(); mavenCentral(); gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "com.google.devtools.ksp" && requested.version == "2.0.21-1.0.28") {
                useModule("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.0.21-1.0.28")
            }
        }
    }
}
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories {
    providers.gradleProperty("mmbHomeSdkRepo").orNull?.let { location ->
        exclusiveContent {
            forRepository { maven { url = uri(file(location)) } }
            filter { includeModule("com.google.android.gms", "play-services-home"); includeModule("com.google.android.gms", "play-services-home-types") }
        }
    }
    google(); maven { name = "CentralMirror"; url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }; mavenCentral()
} }
rootProject.name = "MundoMagiaBR"
include(":app", ":core:domain")
