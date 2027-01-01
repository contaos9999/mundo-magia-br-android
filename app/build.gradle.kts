import java.security.MessageDigest
import java.util.concurrent.TimeUnit

plugins { id("com.android.application"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.devtools.ksp") }
// The production PIN KDF is mandatory. CI provides one verified build for
// every consumer. Local app builds may generate the same bundle from source.
val suppliedPinNative=providers.environmentVariable("MMB_PIN_NATIVE_DIR").orNull?.let{file(it)}
val pinNativeDir=suppliedPinNative?:layout.buildDirectory.dir("pin-native").get().asFile
val pinBuilder=rootProject.file("scripts/build_pin_kdf.sh")
val pinVerifier=rootProject.file("scripts/verify_pin_kdf.py")
// Gradle 9 no longer runs commands through the project.
interface BuildTools { @get:javax.inject.Inject val operations: ExecOperations }
val tools=objects.newInstance<BuildTools>().operations
val preparePinNative=tasks.register("preparePinNative"){
    inputs.files(pinBuilder,pinVerifier,rootProject.file("integrations/pin-kdf/pin_kdf.c"))
    if(suppliedPinNative==null){
        outputs.dir(pinNativeDir)
        doLast{
            pinNativeDir.deleteRecursively()
            tools.exec{workingDir(rootProject.projectDir);commandLine("bash",pinBuilder.absolutePath,pinNativeDir.absolutePath)}
        }
    }
}
val verifyPinNative=tasks.register("verifyPinNative"){
    dependsOn(preparePinNative)
    doLast{
        tools.exec{workingDir(rootProject.projectDir);commandLine("python3",pinVerifier.absolutePath,pinNativeDir.absolutePath)}
    }
}
val homeSdkEnabled=providers.gradleProperty("mmbHomeSdkRepo").isPresent
// Opt-in laboratory only: real upstream JNI/JARs built from the verified revision.
val matterSdkDir=providers.gradleProperty("mmbMatterAndroidSdkDir").orNull?.let { file(it) }
val matterRevision="3bcdd56ba54fb88b2afb4bfef575014671df7aa7"
val narrationDir=providers.gradleProperty("mmbNarrationDir").orNull?.let{file(it)}
val privateSpellAudioDir=providers.gradleProperty("mmbPrivateSpellAudioDir").orNull?.let{file(it)}
val privateRelease=providers.gradleProperty("mmbPrivateRelease").map{it.toBooleanStrict()}.orElse(false).get()
fun requirePrivateExecution(){
    if(providers.environmentVariable("GITHUB_ACTIONS").orNull=="true"){
        val proc=ProcessBuilder("python3",rootProject.file("scripts/private_execution_boundary.py").absolutePath)
            .directory(rootProject.projectDir).redirectErrorStream(true).start()
        require(proc.waitFor(30,TimeUnit.SECONDS).also{if(!it)proc.destroyForcibly()} &&
            proc.exitValue()==0) { "Personal media requires the authorized isolated private execution boundary" }
    }
}
if(privateRelease){
    requirePrivateExecution()
    require(privateSpellAudioDir!=null&&narrationDir!=null) { "Personal release requires the approved spell and narration directories" }
}
if(privateSpellAudioDir!=null){
    requirePrivateExecution()
    val archivePath="private-spell-audio/catalogue62.zip"
    require(privateSpellAudioDir.walkTopDown().filter{it.isFile}
        .map{it.relativeTo(privateSpellAudioDir).invariantSeparatorsPath}.toList()==listOf(archivePath))
    val archive=privateSpellAudioDir.resolve(archivePath)
    require(archive.length() in 1L..6L*1024*1024)
    val digest=MessageDigest.getInstance("SHA-256").digest(archive.readBytes()).joinToString(""){"%02x".format(it.toInt() and 255)}
    require(digest=="826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b")
}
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
    val provenance = narrationDir.resolve("narration-provenance.json")
    if (provenance.isFile && provenance.readText().contains("private-personal-noncommercial")) {
        requirePrivateExecution()
    }
    val rows=narrationDir.resolve("SHA256SUMS").readLines().filter{it.isNotBlank()}.associate{line->
        require(line.matches(Regex("[0-9a-f]{64}  assets/narration/([0-9a-f]{64}\\.ogg|inventory.txt)")))
        line.substring(66) to line.substring(0,64)
    }
    val inventory=narrationDir.resolve("assets/narration/inventory.txt").readLines()
    require(inventory.size in 200..275&&inventory.distinct().size==inventory.size&&inventory.all{it.matches(Regex("[0-9a-f]{64}"))})
    if(privateRelease)require(inventory.size==275) { "Personal release requires exactly 275 narration clips" }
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
// The complete APK for one kind of phone: only its processor, native code without debug data, and
// the app not debuggable, so Android runs it at full speed. Same name and same key: it installs
// over the previous one. The value is the processor, for example -PmmbPhoneApk=arm64-v8a.
val phoneAbi=providers.gradleProperty("mmbPhoneApk").orNull
require(phoneAbi==null||(phoneAbi in setOf("arm64-v8a","x86_64")&&virtualNativeDir==null)) { "mmbPhoneApk must be arm64-v8a or x86_64" }
val stripTool=providers.gradleProperty("mmbStripTool").orElse("llvm-strip").get()
val phoneNativeDir=layout.buildDirectory.dir("phone-native")
// The originals were verified above; the copies lose only what a debugger reads.
val stripPhoneNative=if(phoneAbi!=null&&matterSdkDir!=null)tasks.register("stripPhoneNative"){
    val source=matterSdkDir.resolve("jni/"+phoneAbi)
    inputs.dir(source);inputs.property("tool",stripTool);outputs.dir(phoneNativeDir)
    doLast{
        val out=phoneNativeDir.get().asFile
        out.deleteRecursively()
        val target=out.resolve(phoneAbi).apply{mkdirs()}
        for(name in listOf("libCHIPController.so","libc++_shared.so")){
            tools.exec{commandLine(stripTool,"--strip-unneeded","-o",target.resolve(name).absolutePath,source.resolve(name).absolutePath)}
            check(target.resolve(name).length() in 1L until source.resolve(name).length()){"Native library was not reduced: "+name}
        }
    }
} else null
val castReceiverId=providers.gradleProperty("mmbCastReceiverId").orElse("").get()
require(castReceiverId.isEmpty()||castReceiverId.matches(Regex("[0-9a-fA-F]{8}")))
// The commit the source came from, read straight from the checkout: no git command, so it also
// works where git refuses a tree owned by another user. Empty outside a checkout.
fun sourceCommit():String {
    val dot=rootProject.file(".git")
    val git=if(dot.isFile) rootProject.file(dot.readText().trim().removePrefix("gitdir: ")) else dot
    if(!git.resolve("HEAD").isFile) return ""
    val head=git.resolve("HEAD").readText().trim()
    val common=git.resolve("commondir").takeIf{it.isFile}?.let{git.resolve(it.readText().trim())}?:git
    val sha=if(!head.startsWith("ref: ")) head else {
        val ref=head.removePrefix("ref: ")
        listOf(git,common).map{it.resolve(ref)}.firstOrNull{it.isFile}?.readText()?.trim()
            ?:common.resolve("packed-refs").takeIf{it.isFile}?.readLines()?.firstOrNull{it.endsWith(" "+ref)}?.substringBefore(' ').orEmpty()
    }
    return sha.takeIf{it.matches(Regex("[0-9a-f]{40}"))}.orEmpty()
}
android {
    namespace = "br.com.mundomagia.app"
    androidResources.noCompress.add("ogg")
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { applicationId = if(virtualNativeDir!=null) "br.com.mundomagia.app.matterlab" else "br.com.mundomagia.app"; buildConfigField("boolean","MATTER_VIRTUAL_LAB",(virtualNativeDir!=null).toString()); minSdk = 31; targetSdk = 36; versionCode = 13; versionName = "5.0.0-dev-preview.8"; buildConfigField("String","SOURCE_COMMIT","\""+sourceCommit()+"\""); testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"; buildConfigField("String","CAST_RECEIVER_ID","\""+castReceiverId+"\"") }
    sourceSets.getByName("main").jniLibs.directories.add(pinNativeDir.resolve("jni").path)
    providers.gradleProperty("mmbV3pExtraAssets").orNull?.let {
        sourceSets.getByName("debug").assets.directories.add(file(it).path)
    }

    sourceSets.getByName("main").resources.directories.add(pinNativeDir.resolve("notices").path)
    defaultConfig.buildConfigField("boolean","PRIVATE_SPELL_AUDIO_BUNDLED","false")
    if(privateSpellAudioDir!=null){
        sourceSets.getByName("debug").assets.directories.add(privateSpellAudioDir.path)
        buildTypes.getByName("debug").buildConfigField("boolean","PRIVATE_SPELL_AUDIO_BUNDLED","true")
        if(privateRelease){
            sourceSets.getByName("release").assets.directories.add(privateSpellAudioDir.path)
            buildTypes.getByName("release").buildConfigField("boolean","PRIVATE_SPELL_AUDIO_BUNDLED","true")
        }
    }
    // The producer strips the library before computing its hash. Preserve the
    // exact reviewed bytes when AGP assembles either release or debug.
    packaging.jniLibs.keepDebugSymbols.add("**/libmmb_pin_kdf.so")
    sourceSets.getByName("main").kotlin.directories.add(if(homeSdkEnabled) "src/homeSdk/java" else "src/noHomeSdk/java")
    sourceSets.getByName("main").kotlin.directories.add(if (matterSdkDir != null) "src/matterSdk/java" else "src/noMatterSdk/java")
    if(matterSdkDir!=null){
        sourceSets.getByName("main").jniLibs.directories.add((if(phoneAbi!=null)phoneNativeDir.get().asFile else (virtualNativeDir?:matterSdkDir).resolve("jni")).path)
        sourceSets.getByName("androidTest").kotlin.directories.add("src/matterSdkAndroidTest/java")
        defaultConfig.ndk.abiFilters.addAll(if(virtualNativeDir!=null) listOf("x86_64") else listOf("arm64-v8a","x86_64"))
    }
    if(phoneAbi!=null){
        defaultConfig.ndk.abiFilters.clear();defaultConfig.ndk.abiFilters.add(phoneAbi)
        buildTypes.getByName("debug").isDebuggable=false
    }
    if(interopDir!=null){
        sourceSets.getByName("androidTest").kotlin.directories.add("src/matterInteropAndroidTest/java")
        sourceSets.getByName("androidTest").assets.directories.add(interopDir.path)
    }
    if(narrationDir!=null){
        sourceSets.getByName("main").assets.directories.add(narrationDir.resolve("assets").path)
        sourceSets.getByName("androidTest").kotlin.directories.add("src/narrationAndroidTest/java")
        androidResources.noCompress.add("ogg")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        if(virtualNativeDir!=null) variant.enable=false
    }
}
tasks.matching { it.name=="preBuild" || it.name.matches(Regex("merge.*JniLibFolders")) ||
    it.name.matches(Regex("process.*JavaRes")) }.configureEach{dependsOn(verifyPinNative);stripPhoneNative?.let{dependsOn(it)}}
kotlin {
    jvmToolchain(17)
    // The required checks turn it on, so a new warning stops there instead of piling up.
    compilerOptions.allWarningsAsErrors.set(providers.gradleProperty("mmbWarningsAsErrors").map{it.toBoolean()}.orElse(false))
}
dependencies {
    implementation("com.google.guava:guava:33.8.0-android")
    implementation(project(":core:domain"))
    if(matterSdkDir!=null)implementation(files(matterJars.map{matterSdkDir.resolve("jars/"+it)}))
    implementation("androidx.fragment:fragment-ktx:1.9.2")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("com.google.android.gms:play-services-cast-framework:23.0.0")
    if(homeSdkEnabled){
        implementation("com.google.android.gms:play-services-home:17.12.0")
        implementation("com.google.android.gms:play-services-home-types:17.12.0")
    }else implementation("com.google.android.gms:play-services-home:16.0.0")
    implementation("com.google.ar:core:1.58.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    // Draws and reads the square invitation code on the phone itself. No network and no Google service.
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    androidTestImplementation(kotlin("test"))
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }


// MMBR_V3S_COROUTINES_ABI
dependencies {
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}

tasks.register("verifyHomeCoroutineAbi") {
    doLast {
        val artifacts = configurations
            .getByName("debugRuntimeClasspath")
            .resolvedConfiguration.resolvedArtifacts

        val core = artifacts.single {
            it.moduleVersion.id.group == "org.jetbrains.kotlinx" &&
            it.moduleVersion.id.name == "kotlinx-coroutines-core-jvm"
        }

        check(core.moduleVersion.id.version == "1.11.0")

        check(artifacts.any {
            it.moduleVersion.id.group == "org.jetbrains.kotlinx" &&
            it.moduleVersion.id.name == "kotlinx-coroutines-android" &&
            it.moduleVersion.id.version == "1.11.0"
        })

        val javap = File(
            System.getProperty("java.home"), "bin/javap"
        )

        val proc = ProcessBuilder(
            javap.absolutePath,
            "-p", "-s", "-classpath",
            core.file.absolutePath,
            "kotlinx.coroutines.sync.Mutex"
        ).redirectErrorStream(true).start()

        val output = proc.inputStream.bufferedReader().readText()
        check(proc.waitFor() == 0)

        check(output.contains("static void unlock\$default("))
        check(output.contains(
            "(Lkotlinx/coroutines/sync/Mutex;Ljava/lang/Object;ILjava/lang/Object;)V"
        ))

        println("HOME_COROUTINE_ABI_PASS 1.11.0")
    }
}

tasks.matching {
    it.name == "preDebugBuild"
}.configureEach {
    dependsOn("verifyHomeCoroutineAbi")
}
