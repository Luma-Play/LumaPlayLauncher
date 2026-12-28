/*
 * Copyright (C) 2026 Luma-Play contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.lumaplay.desktop

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.Properties

class MicrosoftDeviceAuth {
    private val http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(20))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build()

    fun signIn(progress: (String) -> Unit): MinecraftAccount {
        val clientId = configuredClientId()
        val deviceCode = postForm(
            "$LOGIN_BASE/consumers/oauth2/v2.0/devicecode",
            mapOf(
                "client_id" to clientId,
                "scope" to "XboxLive.signin offline_access"
            )
        )
        val verificationUri = deviceCode.getString("verification_uri")
        val userCode = deviceCode.getString("user_code")
        val approvalPrompt = "Open $verificationUri and enter code $userCode"
        progress(approvalPrompt)
        if (Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().browse(URI(verificationUri))
            } catch (exception: Exception) {
                progress("$approvalPrompt (browser could not be opened: ${exception.message})")
            }
        }

        val token = pollForMicrosoftToken(
            clientId = clientId,
            deviceCode = deviceCode.getString("device_code"),
            intervalSeconds = deviceCode.get("interval")?.asInt ?: 5,
            expiresInSeconds = deviceCode.get("expires_in")?.asInt ?: 900,
            progress = { message -> progress("$approvalPrompt — $message") }
        )

        progress("Verifying Xbox Live and Minecraft access…")
        val xbox = postJson(
            "https://user.auth.xboxlive.com/user/authenticate",
            """{"Properties":{"AuthMethod":"RPS","SiteName":"user.auth.xboxlive.com","RpsTicket":"d=${token.getString("access_token")}"},"RelyingParty":"http://auth.xboxlive.com","TokenType":"JWT"}"""
        )
        val xboxToken = xbox.getString("Token")
        val userHash = xbox.getAsJsonObject("DisplayClaims")
            .getAsJsonArray("xui").first().asJsonObject.getString("uhs")
        val xsts = postJson(
            "https://xsts.auth.xboxlive.com/xsts/authorize",
            """{"Properties":{"SandboxId":"RETAIL","UserTokens":["$xboxToken"]},"RelyingParty":"rp://api.minecraftservices.com/","TokenType":"JWT"}"""
        )
        val xstsToken = xsts.getString("Token")
        val minecraftAuth = postJson(
            "https://api.minecraftservices.com/authentication/login_with_xbox",
            """{"identityToken":"XBL3.0 x=$userHash;$xstsToken"}"""
        )
        val minecraftToken = minecraftAuth.getString("access_token")
        val headers = mapOf("Authorization" to "Bearer $minecraftToken")

        progress("Checking Minecraft: Java Edition ownership…")
        val entitlements = getJson("https://api.minecraftservices.com/entitlements/mcstore", headers)
        val ownedProducts = entitlements.getAsJsonArray("items")
        check(ownedProducts != null && ownedProducts.size() > 0) {
            "This Microsoft account does not own Minecraft: Java Edition."
        }
        val profile = getJson("https://api.minecraftservices.com/minecraft/profile", headers)
        val account = MinecraftAccount(
            name = profile.getString("name"),
            uuid = profile.getString("id"),
            accessToken = minecraftToken
        )
        progress("Signed in as ${account.name}; Minecraft ownership verified")
        return account
    }

    private fun configuredClientId(): String {
        val fromEnvironment = System.getenv("LUMAPLAY_MICROSOFT_CLIENT_ID")?.trim()
        if (!fromEnvironment.isNullOrEmpty()) return fromEnvironment
        val properties = Properties()
        val configFile = java.io.File(System.getProperty("user.home"), ".lumaplay/desktop.properties")
        if (configFile.isFile) configFile.inputStream().use(properties::load)
        return properties.getProperty("microsoft.clientId")?.trim()
            ?.takeIf(String::isNotEmpty)
            ?: throw IllegalStateException(
                "Microsoft client ID is not configured. Set LUMAPLAY_MICROSOFT_CLIENT_ID or microsoft.clientId in ${configFile.absolutePath}."
            )
    }

    private fun pollForMicrosoftToken(
        clientId: String,
        deviceCode: String,
        intervalSeconds: Int,
        expiresInSeconds: Int,
        progress: (String) -> Unit
    ): JsonObject {
        var interval = intervalSeconds.coerceAtLeast(1)
        val expiresAt = System.currentTimeMillis() + expiresInSeconds * 1000L
        val endpoint = "$LOGIN_BASE/consumers/oauth2/v2.0/token"
        while (System.currentTimeMillis() < expiresAt) {
            Thread.sleep(interval * 1000L)
            val response = postForm(
                endpoint,
                mapOf(
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                    "client_id" to clientId,
                    "device_code" to deviceCode
                ),
                allowErrorResponse = true
            )
            when (response.get("error")?.asString) {
                null -> if (response.get("access_token") != null) return response
                "authorization_pending" -> progress("Waiting for Microsoft sign-in approval…")
                "slow_down" -> interval += 5
                else -> throw IllegalStateException(
                    response.get("error_description")?.asString
                        ?: response.get("error")?.asString
                        ?: "Microsoft device sign-in failed"
                )
            }
        }
        throw IllegalStateException("Microsoft sign-in code expired before approval.")
    }

    private fun postForm(
        url: String,
        fields: Map<String, String>,
        allowErrorResponse: Boolean = false
    ): JsonObject {
        val body = fields.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        val request = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofSeconds(45))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .header("User-Agent", "LumaPlay-Desktop/1.0")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        return sendJson(request, allowErrorResponse)
    }

    private fun postJson(url: String, body: String): JsonObject {
        val request = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofSeconds(45))
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .header("User-Agent", "LumaPlay-Desktop/1.0")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        return sendJson(request)
    }

    private fun getJson(url: String, headers: Map<String, String>): JsonObject {
        val builder = HttpRequest.newBuilder(URI(url))
            .timeout(Duration.ofSeconds(45))
            .header("Accept", "application/json")
            .header("User-Agent", "LumaPlay-Desktop/1.0")
            .GET()
        headers.forEach { (name, value) -> builder.header(name, value) }
        return sendJson(builder.build())
    }

    private fun sendJson(request: HttpRequest, allowErrorResponse: Boolean = false): JsonObject {
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        val parsed = JsonParser.parseString(response.body()).asJsonObject
        check(allowErrorResponse || response.statusCode() in 200..299) {
            parsed.get("error_description")?.asString
                ?: parsed.get("Message")?.asString
                ?: parsed.get("error")?.asString
                ?: "Sign-in request failed (HTTP ${response.statusCode()})"
        }
        return parsed
    }

    private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

    private fun JsonObject.getString(name: String): String =
        get(name)?.takeUnless { it.isJsonNull }?.asString
            ?: throw IllegalStateException("Missing '$name' in authentication response")

    private companion object {
        const val LOGIN_BASE = "https://login.microsoftonline.com"
    }
}
