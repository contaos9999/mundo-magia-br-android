pluginManagement {
    buildscript {
        repositories {
            google()
            mavenCentral()
        }
        dependencies {
            classpath(files("/data/data/com.termux/files/home/mmbr-integracoes/toolchain-v3p/r8-9.1.29.jar"))
        }
    }
    repositories {
        // KSP is published to Central. Resolve its exact implementation, not a portal mirror marker.
        mavenCentral { name = "KspCentral"; content { includeGroup("com.google.devtools.ksp") } }
        google(); mavenCentral(); gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "com.google.devtools.ksp" && requested.version == "2.3.11") {
                useModule("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.3.11")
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
    google(); mavenCentral()
} }
rootProject.name = "MundoMagiaBR"
include(":app", ":core:domain")
