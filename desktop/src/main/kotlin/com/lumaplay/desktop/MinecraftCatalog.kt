/*
 * Copyright (C) 2026 Luma-Play contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.lumaplay.desktop

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.Locale
import java.util.zip.ZipInputStream

data class MinecraftVersion(
    val id: String,
    val type: String,
    val url: String,
    val sha1: String,
    val releaseTime: String
)

data class MinecraftAccount(
    val name: String,
    val uuid: String,
    val accessToken: String
)

class MinecraftCatalog {
    val gameDirectory: File = File(System.getProperty("user.home"), ".lumaplay/desktop/game")
    val configFile: File = File(System.getProperty("user.home"), ".lumaplay/desktop.properties")

    fun loadVersions(): List<MinecraftVersion> {
        val manifest = JsonParser.parseString(fetchText(MANIFEST_URL)).asJsonObject
        val list = manifest.getAsJsonArray("versions")
        return list.map { item ->
            val version = item.asJsonObject
            MinecraftVersion(
                id = version.getString("id"),
                type = version.getString("type"),
                url = version.getString("url"),
                sha1 = version.getString("sha1"),
                releaseTime = version.getString("releaseTime")
            )
        }
    }

    fun version(id: String): MinecraftVersion {
        val version = loadVersions().firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Minecraft version $id is not in Mojang's version manifest")
        return version
    }

    companion object {
        const val MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    }
}

class VanillaGame(private val gameDirectory: File) {
    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    fun isInstalled(id: String): Boolean = marker(id).isFile

    fun install(id: String) {
        val version = MinecraftCatalog().version(id)
        val versionDirectory = safeChild(File(gameDirectory, "versions"), id)
        versionDirectory.mkdirs()

        val jsonFile = File(versionDirectory, "$id.json")
        downloadVerified(version.url, jsonFile.toPath(), version.sha1)
        val metadata = JsonParser.parseString(jsonFile.readText()).asJsonObject

        val client = metadata.getAsJsonObject("downloads")?.getAsJsonObject("client")
            ?: error("Mojang did not provide a vanilla client download for $id")
        val clientFile = File(versionDirectory, "$id.jar")
        downloadVerified(client.getString("url"), clientFile.toPath(), client.getString("sha1"))

        val nativesDirectory = File(versionDirectory, "natives")
        nativesDirectory.mkdirs()
        val classpath = mutableListOf(clientFile.absolutePath)
        downloadLibraries(metadata, classpath, nativesDirectory)
        downloadAssets(metadata)

        marker(id).apply {
            parentFile.mkdirs()
            writeText("installed\n")
        }
    }

    fun launch(id: String, account: MinecraftAccount) {
        if (!isInstalled(id)) install(id)
        val versionDirectory = safeChild(File(gameDirectory, "versions"), id)
        val metadata = JsonParser.parseString(File(versionDirectory, "$id.json").readText()).asJsonObject
        val clientFile = File(versionDirectory, "$id.jar")
        val nativesDirectory = File(versionDirectory, "natives")
        val assetsDirectory = File(gameDirectory, "assets")
        val classpath = mutableListOf(clientFile.absolutePath)
        downloadLibraries(metadata, classpath, nativesDirectory)

        val mainClass = metadata.getString("mainClass")
        val javaExecutable = File(
            File(System.getProperty("java.home"), "bin"),
            if (System.getProperty("os.name").lowercase(Locale.ROOT).contains("win")) "java.exe" else "java"
        )
        require(javaExecutable.isFile) { "Java executable not found: $javaExecutable" }

        val replacements = mapOf(
            "\${auth_player_name}" to account.name,
            "\${auth_session}" to "token:${account.accessToken}:${account.uuid}",
            "\${version_name}" to id,
            "\${game_directory}" to gameDirectory.absolutePath,
            "\${game_assets}" to assetsDirectory.absolutePath,
            "\${assets_root}" to assetsDirectory.absolutePath,
            "\${assets_index_name}" to metadata.getAsJsonObject("assetIndex").getString("id"),
            "\${auth_uuid}" to account.uuid,
            "\${auth_access_token}" to account.accessToken,
            "\${clientid}" to "",
            "\${auth_xuid}" to "",
            "\${user_type}" to "msa",
            "\${version_type}" to "LumaPlay",
            "\${user_properties}" to "{}",
            "\${classpath}" to classpath.joinToString(File.pathSeparator),
            "\${classpath_separator}" to File.pathSeparator,
            "\${natives_directory}" to nativesDirectory.absolutePath,
            "\${launcher_name}" to "LumaPlay",
            "\${launcher_version}" to "1.0.0"
        )

        val command = mutableListOf(javaExecutable.absolutePath)
        val arguments = metadata.getAsJsonObject("arguments")
        val jvmArguments: List<String>
        val gameArguments: List<String>
        if (arguments != null) {
            jvmArguments = parseArguments(arguments.getAsJsonArray("jvm"))
            gameArguments = parseArguments(arguments.getAsJsonArray("game"))
        } else {
            jvmArguments = listOf(
                "-Xmx2G",
                "-Djava.library.path=${nativesDirectory.absolutePath}",
                "-cp",
                classpath.joinToString(File.pathSeparator)
            )
            gameArguments = splitLegacyArguments(metadata.getString("minecraftArguments"))
        }
        val expandedJvmArguments = jvmArguments.map { argument ->
            replacements.entries.fold(argument) { value, replacement ->
                value.replace(replacement.key, replacement.value)
            }
        }
        command += expandedJvmArguments
        if (expandedJvmArguments.none { it.startsWith("-Djava.library.path=") }) {
            command += "-Djava.library.path=${nativesDirectory.absolutePath}"
        }
        if ("-cp" !in expandedJvmArguments && "--class-path" !in expandedJvmArguments) {
            command += listOf("-cp", classpath.joinToString(File.pathSeparator))
        }
        command += mainClass
        command += gameArguments.map { argument ->
            replacements.entries.fold(argument) { value, replacement ->
                value.replace(replacement.key, replacement.value)
            }
        }

        val process = ProcessBuilder(command)
            .directory(gameDirectory)
            .redirectErrorStream(true)
            .start()
        Thread({
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { println("[Minecraft $id] $it") }
            }
        }, "lumaplay-game-output").apply {
            isDaemon = true
            start()
        }
    }

    private fun downloadLibraries(metadata: JsonObject, classpath: MutableList<String>, nativesDirectory: File) {
        val libraries = metadata.getAsJsonArray("libraries") ?: return
        val windowsArch = if (System.getProperty("os.arch").contains("64")) "64" else "32"
        libraries.forEach { element ->
            val library = element.asJsonObject
            if (!allowedOnWindows(library)) return@forEach
            val downloads = library.getAsJsonObject("downloads")
            val artifact = downloads?.getAsJsonObject("artifact")
            if (artifact != null) {
                val target = safeChild(File(gameDirectory, "libraries"), artifact.getString("path"))
                downloadVerified(artifact.getString("url"), target.toPath(), artifact.getString("sha1"))
                classpath += target.absolutePath
            }

            val nativeTemplate = library.getAsJsonObject("natives")?.getString("windows")
            if (nativeTemplate != null && downloads != null) {
                val classifierName = nativeTemplate.replace("\${arch}", windowsArch)
                val nativeArtifact = downloads.getAsJsonObject("classifiers")?.getAsJsonObject(classifierName)
                    ?: return@forEach
                val target = safeChild(File(gameDirectory, "libraries"), nativeArtifact.getString("path"))
                downloadVerified(nativeArtifact.getString("url"), target.toPath(), nativeArtifact.getString("sha1"))
                extractNatives(target, nativesDirectory)
            }
        }
    }

    private fun downloadAssets(metadata: JsonObject) {
        val assetIndex = metadata.getAsJsonObject("assetIndex")
            ?: throw IllegalStateException("Mojang did not provide an asset index")
        val indexId = assetIndex.getString("id")
        val indexFile = safeChild(File(gameDirectory, "assets/indexes"), "$indexId.json")
        downloadVerified(assetIndex.getString("url"), indexFile.toPath(), assetIndex.getString("sha1"))
        val objects = JsonParser.parseString(indexFile.readText()).asJsonObject.getAsJsonObject("objects")
        objects.entrySet().forEach { (_, objectValue) ->
            val asset = objectValue.asJsonObject
            val hash = asset.getString("hash")
            val target = safeChild(File(gameDirectory, "assets/objects"), "${hash.take(2)}/$hash")
            downloadVerified("https://resources.download.minecraft.net/${hash.take(2)}/$hash", target.toPath(), hash)
        }
    }

    private fun parseArguments(arguments: JsonArray?): List<String> {
        if (arguments == null) return emptyList()
        return buildList {
            arguments.forEach { argument ->
                if (argument.isJsonPrimitive) {
                    add(argument.asString)
                } else {
                    val spec = argument.asJsonObject
                    if (allowedOnWindows(spec)) {
                        val value = spec.get("value")
                        if (value.isJsonArray) value.asJsonArray.forEach { add(it.asString) }
                        else add(value.asString)
                    }
                }
            }
        }
    }

    private fun allowedOnWindows(element: JsonObject): Boolean {
        val rules = element.getAsJsonArray("rules") ?: return true
        var allowed = false
        rules.forEach { ruleElement ->
            val rule = ruleElement.asJsonObject
            val os = rule.getAsJsonObject("os")
            val osMatches = os == null || (
                (os.get("name") == null || os.get("name").asString == "windows") &&
                    (os.get("arch") == null || System.getProperty("os.arch").contains(os.get("arch").asString))
                )
            val features = rule.getAsJsonObject("features")
                val featuresMatch = features == null || features.entrySet().all { !it.value.asBoolean }
            if (osMatches && featuresMatch) allowed = rule.getString("action") == "allow"
        }
        return allowed
    }

    private fun splitLegacyArguments(value: String): List<String> =
        Regex("\"([^\"]*)\"|'([^']*)'|(\\S+)")
            .findAll(value)
            .map { match -> match.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: "" }
            .toList()

    private fun downloadVerified(url: String, target: Path, expectedSha1: String) {
        if (Files.isRegularFile(target)) {
            try {
                verifySha1(target, expectedSha1, url)
                return
            } catch (_: IllegalStateException) {
                // Replace a stale or damaged file with a freshly verified download.
            }
        }

        Files.createDirectories(target.parent)
        val temporary = target.resolveSibling("${target.fileName}.part")
        Files.deleteIfExists(temporary)
        val request = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofMinutes(2))
            .header("User-Agent", "LumaPlay-Desktop/1.0")
            .GET()
            .build()
        try {
            val response = http.send(request, HttpResponse.BodyHandlers.ofFile(temporary))
            check(response.statusCode() in 200..299) { "Download failed (${response.statusCode()}): $url" }
            verifySha1(temporary, expectedSha1, url)
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: UnsupportedOperationException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (exception: Exception) {
            Files.deleteIfExists(temporary)
            throw exception
        }
    }

    private fun extractNatives(archive: File, destination: File) {
        val root = destination.toPath().toAbsolutePath().normalize()
        ZipInputStream(ByteArrayInputStream(archive.readBytes())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                val output = root.resolve(entry.name).normalize()
                require(output.startsWith(root)) { "Native archive contains an invalid path" }
                Files.createDirectories(output.parent)
                Files.copy(zip, output, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun marker(id: String) = File(safeChild(File(gameDirectory, "versions"), id), ".installed")

    companion object {
        private fun safeChild(parent: File, path: String): File {
            val base = parent.toPath().toAbsolutePath().normalize()
            val resolved = base.resolve(path).normalize()
            require(resolved.startsWith(base)) { "Invalid path from version metadata: $path" }
            return resolved.toFile()
        }

    }
}

internal fun verifySha1(bytes: ByteArray, expectedSha1: String, source: String) {
    require(expectedSha1.matches(Regex("[0-9a-fA-F]{40}"))) { "Invalid or missing SHA-1 for $source" }
    check(sha1Hex(bytes).equals(expectedSha1, ignoreCase = true)) { "SHA-1 verification failed: $source" }
}

private fun verifySha1(path: Path, expectedSha1: String, source: String) {
    require(expectedSha1.matches(Regex("[0-9a-fA-F]{40}"))) { "Invalid or missing SHA-1 for $source" }
    val digest = MessageDigest.getInstance("SHA-1")
    Files.newInputStream(path).use { input ->
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it) }
    check(actual.equals(expectedSha1, ignoreCase = true)) { "SHA-1 verification failed: $source" }
}

private fun sha1Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

private fun JsonObject.getString(name: String): String =
    get(name)?.takeUnless { it.isJsonNull }?.asString
        ?: throw IllegalStateException("Missing '$name' in Mojang metadata")

private fun fetchText(url: String): String {
    val request = HttpRequest.newBuilder(URI(url))
        .timeout(Duration.ofSeconds(45))
        .header("User-Agent", "LumaPlay-Desktop/1.0")
        .GET()
        .build()
    val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
    check(response.statusCode() in 200..299) { "Request failed (${response.statusCode()}): $url" }
    return response.body()
}
