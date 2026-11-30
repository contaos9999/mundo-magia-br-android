pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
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
