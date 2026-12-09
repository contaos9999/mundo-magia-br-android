import java.security.MessageDigest

plugins { id("com.android.application"); kotlin("android"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }
// Isolated RNF06 feasibility build only. Canonical builds stay unchanged.
val pinNativeDir=providers.gradleProperty("mmbPinNativeDir").orNull?.let{file(it)}
if(pinNativeDir!=null){
    val lib=pinNativeDir.resolve("jni/x86_64/libmmb_pin_kdf.so")
    require(lib.isFile&&lib.length()>0)
    val manifest=pinNativeDir.resolve("SHA256SUMS").readText().trim()
    require(manifest.matches(Regex("[0-9a-f]{64}  jni/x86_64/libmmb_pin_kdf.so")))
    val actual=MessageDigest.getInstance("SHA-256").digest(lib.readBytes()).joinToString(""){"%02x".format(it.toInt() and 255)}
    require(manifest.substring(0,64)==actual)
    require(pinNativeDir.resolve("jni").walkTopDown().filter{it.isFile}.map{it.relativeTo(pinNativeDir).invariantSeparatorsPath}.toSet()==setOf("jni/x86_64/libmmb_pin_kdf.so"))
}
val homeSdkEnabled=providers.gradleProperty("mmbHomeSdkRepo").isPresent
// Opt-in laboratory only: real upstream JNI/JARs built from the verified revision.
val matterSdkDir=providers.gradleProperty("mmbMatterAndroidSdkDir").orNull?.let { file(it) }
val matterRevision="3bcdd56ba54fb88b2afb4bfef575014671df7aa7"
val narrationDir=providers.gradleProperty("mmbNarrationDir").orNull?.let{file(it)}
val interopDir=providers.gradleProperty("mmbMatterInteropFixtureDir").orNull?.let{file(it)}
val virtualNativeDir=providers.gradleProperty("mmbMatterVirtualNativeDir").orNull?.let{file(it)}
require((interopDir!=null)==(virtualNativeDir!=null))
if(interopDir!=null){
    require(matterSdkDir!=null)
    val public=interopDir.resolve("matter-virtual-lab")
    val expected=setOf("paa.der","pai.der","dac.der","cd.der","cd-signer.der","paa.crl","pai.crl")
    require(interopDir.list()?.toSet()==setOf("matter-virtual-lab")&&public.list()?.toSet()==expected)
    require(expected.all{public.resolve(it).isFile&&public.resolve(it).length() in 1..8192})
}
if(narrationDir!=null){
    val rows=narrationDir.resolve("SHA256SUMS").readLines().filter{it.isNotBlank()}.associate{line->
        require(line.matches(Regex("[0-9a-f]{64}  assets/narration/([0-9a-f]{64}\\.ogg|inventory.txt)")))
        line.substring(66) to line.substring(0,64)
    }
    val inventory=narrationDir.resolve("assets/narration/inventory.txt").readLines()
    require(inventory.size in 200..255&&inventory.distinct().size==inventory.size&&inventory.all{it.matches(Regex("[0-9a-f]{64}"))})
    require(rows.keys==inventory.map{"assets/narration/"+it+".ogg"}.toSet()+"assets/narration/inventory.txt")
    rows.forEach{(path,expected)->
        val source=narrationDir.resolve(path);require(source.isFile&&source.length()>0)
        val digest=MessageDigest.getInstance("SHA-256")
        source.inputStream().use{input->val buffer=ByteArray(65536);while(true){val size=input.read(buffer);if(size<0)break;digest.update(buffer,0,size)}}
        require(digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==expected)
    }
}
val matterJars=listOf("CHIPController.jar","CHIPInteractionModel.jar","OnboardingPayload.jar","AndroidPlatform.jar",
    "libMatterJson.jar","libMatterTlv.jar","CHIPClusters.jar","CHIPClusterID.jar")
if(matterSdkDir!=null){
    require(!matterSdkDir.resolve("purpose.txt").exists())
    require(matterSdkDir.resolve("revision.txt").readText().trim()==matterRevision)
    val patch = rootProject.file("integrations/matter/android/commissioning-ipk.patch")
    val patchDigest = MessageDigest.getInstance("SHA-256").digest(patch.readBytes())
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    require(matterSdkDir.resolve("patch.sha256").readText().trim() == patchDigest)
    val expected=matterJars.map{"jars/"+it}+listOf("arm64-v8a","x86_64").flatMap{abi->
        listOf("libCHIPController.so","libc++_shared.so").map{"jni/"+abi+"/"+it}
    }
    val sums=matterSdkDir.resolve("SHA256SUMS").readLines().filter{it.isNotBlank()}.associate{line->
        require(line.matches(Regex("[0-9a-f]{64}  [A-Za-z0-9_./+-]+")))
        line.substring(66) to line.substring(0,64)
    }
    require(sums.keys==expected.toSet())
    expected.forEach{path->
        val source=matterSdkDir.resolve(path)
        require(source.isFile&&source.length()>0)
        val digest=MessageDigest.getInstance("SHA-256")
        source.inputStream().use{input->val buffer=ByteArray(65536);while(true){val size=input.read(buffer);if(size<0)break;digest.update(buffer,0,size)}}
        require(digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==sums[path])
    }
}
if(virtualNativeDir!=null){
    require(virtualNativeDir.canonicalFile!=matterSdkDir?.canonicalFile)
    require(virtualNativeDir.resolve("purpose.txt").readText().trim()=="virtual-matter-emulator-only-v1")
    require(virtualNativeDir.resolve("revision.txt").readText().trim()==matterRevision)
    fun digest(file:java.io.File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it.toInt() and 255)}
    require(virtualNativeDir.resolve("base-patch.sha256").readText().trim()==digest(rootProject.file("integrations/matter/android/commissioning-ipk.patch")))
    require(virtualNativeDir.resolve("builder.sha256").readText().trim()==digest(rootProject.file("scripts/build_matter_virtual_android_sdk.sh")))
    val expected=setOf("jni/x86_64/libCHIPController.so","jni/x86_64/libc++_shared.so")
    val rows=virtualNativeDir.resolve("SHA256SUMS").readLines()
    require(rows.size==expected.size&&rows.all{it.matches(Regex("[0-9a-f]{64}  [A-Za-z0-9_./+-]+"))})
    val sums=rows.associate{it.substring(66) to it.substring(0,64)}
    require(sums.keys==expected)
    require(virtualNativeDir.resolve("jni").walkTopDown().filter{it.isFile}.map{it.relativeTo(virtualNativeDir).invariantSeparatorsPath}.toSet()==expected)
    expected.forEach{path->val source=virtualNativeDir.resolve(path);require(source.isFile&&source.length()>0&&digest(source)==sums[path])}
    layout.buildDirectory.set(layout.projectDirectory.dir("build/matter-virtual-lab"))
}
val castReceiverId=providers.gradleProperty("mmbCastReceiverId").orElse("").get()
require(castReceiverId.isEmpty()||castReceiverId.matches(Regex("[0-9a-fA-F]{8}")))
android {
    namespace = "br.com.mundomagia.app"
    compileSdk = 35
    defaultConfig { applicationId = if(virtualNativeDir!=null) "br.com.mundomagia.app.matterlab" else "br.com.mundomagia.app"; buildConfigField("boolean","MATTER_VIRTUAL_LAB",(virtualNativeDir!=null).toString()); minSdk = 31; targetSdk = 35; versionCode = 12; versionName = "5.0.0-dev-preview.7"; testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"; buildConfigField("String","CAST_RECEIVER_ID","\""+castReceiverId+"\"") }
    defaultConfig.buildConfigField("boolean","PIN_NATIVE_LAB",(pinNativeDir!=null).toString())
    if(pinNativeDir!=null){
        require(matterSdkDir==null&&virtualNativeDir==null)
        sourceSets.getByName("main").jniLibs.srcDir(pinNativeDir.resolve("jni"))
        defaultConfig.ndk.abiFilters.add("x86_64")
        sourceSets.getByName("main").resources.srcDir(pinNativeDir.resolve("notices"))
    }
    sourceSets.getByName("main").java.srcDir(if(homeSdkEnabled) "src/homeSdk/java" else "src/noHomeSdk/java")
    sourceSets.getByName("main").java.srcDir(if (matterSdkDir != null) "src/matterSdk/java" else "src/noMatterSdk/java")
    if(matterSdkDir!=null){
        sourceSets.getByName("main").jniLibs.srcDir((virtualNativeDir?:matterSdkDir).resolve("jni"))
        sourceSets.getByName("androidTest").java.srcDir("src/matterSdkAndroidTest/java")
        defaultConfig.ndk.abiFilters.addAll(if(virtualNativeDir!=null) listOf("x86_64") else listOf("arm64-v8a","x86_64"))
    }
    if(interopDir!=null){
        sourceSets.getByName("androidTest").java.srcDir("src/matterInteropAndroidTest/java")
        sourceSets.getByName("androidTest").assets.srcDir(interopDir)
    }
    if(narrationDir!=null){
        sourceSets.getByName("main").assets.srcDir(narrationDir.resolve("assets"))
        sourceSets.getByName("androidTest").java.srcDir("src/narrationAndroidTest/java")
        androidResources.noCompress.add("ogg")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        if(virtualNativeDir!=null||pinNativeDir!=null) variant.enable=false
    }
}
kotlin { jvmToolchain(17) }
dependencies {
    implementation(project(":core:domain"))
    if(matterSdkDir!=null)implementation(files(matterJars.map{matterSdkDir.resolve("jars/"+it)}))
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
    implementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    androidTestImplementation(kotlin("test"))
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
