import java.time.Duration
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    java
    id("io.github.lars-lewerenz.spigot-testing") version "0.9.0"
}

repositories {
    mavenCentral()
    maven("https://hub.spigotmc.org/nexus/content/groups/public/")
}

val repositoryRoot = layout.projectDirectory.dir("../..")
val pom = DocumentBuilderFactory.newInstance().newDocumentBuilder()
    .parse(repositoryRoot.file("BetterRTP-Core/pom.xml").asFile)
val pluginVersion = pom.documentElement.childNodes.let { nodes ->
    (0 until nodes.length).map { nodes.item(it) }.first { it.nodeName == "version" }.textContent.trim()
}
val releaseJar = repositoryRoot.file("dist/BetterRTP-$pluginVersion.jar")
val suppliedJar = providers.gradleProperty("betterrtpJar")
val testedJar = layout.file(suppliedJar.map { file(it) }.orElse(provider { releaseJar.asFile }))

// Maven remains the production build. Always package fresh sources, including Shade.
val packagePlugin by tasks.registering(Exec::class) {
    onlyIf("No prebuilt release JAR was supplied") { !suppliedJar.isPresent }
    workingDir(repositoryRoot)
    commandLine(providers.gradleProperty("mavenExecutable").getOrElse("mvn"),
        "-B", "-pl", ":BetterRTP", "clean", "verify")
    if (providers.gradleProperty("mavenOffline").getOrElse("false").toBoolean()) args("-o")
    outputs.file(releaseJar)
    outputs.upToDateWhen { false }
}
val pluginArtifact = files(testedJar).builtBy(packagePlugin)

dependencies {
    compileOnly("org.spigotmc:spigot-api:1.8.8-R0.1-SNAPSHOT")
    compileOnly(pluginArtifact)
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 8
}

// Last patch of each major family, plus important modern API/Java boundaries.
val minecraftVersions = file("versions.txt").readLines()
    .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }

spigotTesting {
    versions = minecraftVersions
    paperVersions = minecraftVersions
    pluginJar.set(testedJar)
    jvmArgs = listOf("-Xms256M", "-Xmx1536M", "-XX:ActiveProcessorCount=2")
    timeout = Duration.ofMinutes(10)
}

tasks.named("generateServerTestHarnessResources") { dependsOn(packagePlugin) }
