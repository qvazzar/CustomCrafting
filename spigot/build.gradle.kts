import groovy.json.JsonSlurper
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipFile

/*
 *       ____ _  _ ____ ___ ____ _  _ ____ ____ ____ ____ ___ _ _  _ ____
 *       |    |  | [__   |  |  | |\/| |    |__/ |__| |___  |  | |\ | | __
 *       |___ |__| ___]  |  |__| |  | |___ |  \ |  | |     |  | | \| |__]
 *
 *       CustomCrafting Recipe creation and management tool for Minecraft
 *                      Copyright (C) 2021  WolfyScript
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

plugins {
    `java-library`
    `maven-publish`
    alias(libs.plugins.goooler.shadow)
    alias(libs.plugins.jfrog.artifactory)
}

repositories {
    mavenCentral()
    mavenLocal()
    maven(url = "https://repo.codemc.io/repository/maven-public/")
    maven(url = "https://repo.papermc.io/repository/maven-public/")
    maven(url = "https://artifacts.wolfyscript.com/artifactory/gradle-dev")
    maven(url = "https://repo.dmulloy2.net/repository/public/")
    maven(url = "https://repo.maven.apache.org/maven2/")
    maven(url = "https://mvn.lumine.io/repository/maven-public/")
    maven(url = "https://repo.oraxen.com/releases")
    maven(url = "https://repo.extendedclip.com/releases/")
    maven(url = "https://repo.dmulloy2.net/repository/public/")
}

dependencies {
    api(libs.bstats)
    compileOnly(libs.mythic.dist)
    compileOnly(libs.io.papermc.paper)
    compileOnly(libs.mojang.authlib)
    compileOnly(libs.jetbrains.annotations)
    compileOnly(libs.netty)
    compileOnly(libs.placeholderapi)
    compileOnly(libs.oraxen)
    compileOnly(libs.wolfyutils.spigot)
    compileOnly(libs.nbtapi)

    testImplementation(platform("org.junit:junit-bom:${property("junit_version")}"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation(libs.io.papermc.paper)
    testImplementation(libs.wolfyutils.spigot) {
        isTransitive = false
    }
    testImplementation("org.mockito:mockito-core:${property("mockito_version")}")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.xerial:sqlite-jdbc:3.50.3.0")
}

tasks.test {
    useJUnitPlatform()
}

java.sourceCompatibility = JavaVersion.VERSION_21

tasks.processResources {
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
    filesMatching("**/*.yml") {
        expand(project.properties)
    }
}

tasks.shadowJar {
    archiveClassifier.set("")
    dependencies {
        include(dependency("com.wolfyscript.customcrafting:.*"))
        include(dependency("${libs.bstats.get().group}:.*"))
    }

    relocate("org.bstats", "com.wolfyscript.customcrafting.bukkit.metrics")
}

publishing {
    publications.create<MavenPublication>("maven") {
        from(components["java"])
        artifact(file("$rootDir/gradle.properties"))
    }
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.withType<Javadoc> {
    options.encoding = "UTF-8"
}

val minecraftVersion = "1.21.11"
val russianLanguageSha1 = "6daa46d0e8f5cbaa19d34002cb291ffc48a2a220"
val englishLanguageSha1 = "58203151a2de14ebbee0c3904bfe8728802c2b1d"
val minecraftClientSha1 = "ba2df812c2d12e0219c489c4cd9a5e1f0760f5bd"
val minecraftCache = File(System.getProperty("user.home"), ".cache/customcrafting/minecraft/$minecraftVersion")
val generatedNames = layout.buildDirectory.file("generated/recipebook/minecraft-names.tsv")

fun File.sha1(): String {
    val digest = MessageDigest.getInstance("SHA-1")
    inputStream().buffered().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var read = input.read(buffer)
        while (read != -1) {
            digest.update(buffer, 0, read)
            read = input.read(buffer)
        }
    }
    return HexFormat.of().formatHex(digest.digest())
}

fun downloadMinecraftResource(url: String, destination: File) {
    val connection = URI.create(url).toURL().openConnection()
    connection.connectTimeout = 15_000
    connection.readTimeout = 60_000
    connection.getInputStream().buffered().use { source ->
        destination.outputStream().buffered().use { source.copyTo(it) }
    }
}

fun cachedLanguage(locale: String, expectedSha1: String, populate: (File) -> Unit): File {
    val cached = minecraftCache.resolve("$locale.json")
    if (cached.isFile && cached.sha1() == expectedSha1) {
        return cached
    }

    Files.createDirectories(minecraftCache.toPath())
    val temporary = Files.createTempFile(minecraftCache.toPath(), locale, ".json").toFile()
    try {
        populate(temporary)
        check(temporary.sha1() == expectedSha1) { "Unexpected Minecraft $minecraftVersion $locale resource checksum" }
        Files.move(temporary.toPath(), cached.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return cached
    } finally {
        Files.deleteIfExists(temporary.toPath())
    }
}

val generateMinecraftNames by tasks.registering {
    inputs.property("minecraftVersion", minecraftVersion)
    inputs.property("russianLanguageSha1", russianLanguageSha1)
    inputs.property("englishLanguageSha1", englishLanguageSha1)
    outputs.file(generatedNames)

    doLast {
        val russian = cachedLanguage("ru_ru", russianLanguageSha1) { target ->
            downloadMinecraftResource("https://resources.download.minecraft.net/6d/$russianLanguageSha1", target)
        }
        val english = cachedLanguage("en_us", englishLanguageSha1) { target ->
            val client = Files.createTempFile(minecraftCache.toPath(), "minecraft-client", ".jar").toFile()
            try {
                downloadMinecraftResource("https://piston-data.mojang.com/v1/objects/$minecraftClientSha1/client.jar", client)
                check(client.sha1() == minecraftClientSha1) { "Unexpected Minecraft $minecraftVersion client checksum" }
                ZipFile(client).use { archive ->
                    val entry = archive.getEntry("assets/minecraft/lang/en_us.json")
                    archive.getInputStream(entry).use { source ->
                        target.outputStream().use { source.copyTo(it) }
                    }
                }
            } finally {
                Files.deleteIfExists(client.toPath())
            }
        }

        // Keep only searchable names from both locales in the generated resource.
        val names = sortedMapOf<String, MutableSet<String>>()
        for (language in listOf(english, russian)) {
            val translations = JsonSlurper().parse(language) as Map<*, *>
            for ((key, value) in translations) {
                if (key is String && value is String &&
                    (key.startsWith("item.minecraft.") || key.startsWith("block.minecraft."))) {
                    val material = key.substringAfter(".minecraft.")
                    if ('.' !in material) {
                        val name = value.replace(Regex("[\\t\\r\\n]+"), " ")
                        names.getOrPut(material) { linkedSetOf() }.add(name)
                    }
                }
            }
        }

        val output = generatedNames.get().asFile
        Files.createDirectories(output.parentFile.toPath())
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            for ((material, translations) in names) {
                writer.appendLine(material + "\t" + translations.joinToString("\t"))
            }
        }
    }
}

tasks.processResources {
    from(generatedNames) {
        into("recipebook")
    }
    dependsOn(generateMinecraftNames)
}
