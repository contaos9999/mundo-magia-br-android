plugins { id("com.android.application"); kotlin("android"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }
val homeSdkEnabled=providers.gradleProperty("mmbHomeSdkRepo").isPresent
val castReceiverId=providers.gradleProperty("mmbCastReceiverId").orElse("").get()
require(castReceiverId.isEmpty()||castReceiverId.matches(Regex("[0-9a-fA-F]{8}")))
android {
    namespace = "br.com.mundomagia.app"
    compileSdk = 35
    defaultConfig { applicationId = "br.com.mundomagia.app"; minSdk = 31; targetSdk = 35; versionCode = 12; versionName = "5.0.0-dev-preview.7"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"; buildConfigField("String","CAST_RECEIVER_ID","\""+castReceiverId+"\"") }
    sourceSets.getByName("main").java.srcDir(if(homeSdkEnabled) "src/homeSdk/java" else "src/noHomeSdk/java")
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(project(":core:domain"))
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.gms:play-services-cast-framework:22.1.0")
    if(homeSdkEnabled){
        implementation("com.google.android.gms:play-services-home:17.1.0")
        implementation("com.google.android.gms:play-services-home-types:17.1.0")
    }else implementation("com.google.android.gms:play-services-home:16.0.0")
    implementation("com.google.ar:core:1.48.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    androidTestImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }
