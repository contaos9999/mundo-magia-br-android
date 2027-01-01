plugins { kotlin("jvm") }
kotlin {
    jvmToolchain(17)
    compilerOptions.allWarningsAsErrors.set(providers.gradleProperty("mmbWarningsAsErrors").map { it.toBoolean() }.orElse(false))
}
dependencies { testImplementation(kotlin("test-junit")); testImplementation("junit:junit:4.13.2") }

tasks.register<JavaExec>("exportNarration") {
    dependsOn(tasks.named("classes"))
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("br.com.mundomagia.domain.ExportNarration")
    val output = layout.buildDirectory.file("narration/source.tsv")
    outputs.file(output)
    args(output.get().asFile.absolutePath)
}
