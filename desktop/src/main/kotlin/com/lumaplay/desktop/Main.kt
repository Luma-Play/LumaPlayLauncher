/*
 * Copyright (C) 2026 Luma-Play contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.lumaplay.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.util.concurrent.atomic.AtomicBoolean

private val Background = Color(0xFF111319)
private val Sidebar = Color(0xFF191C24)
private val Card = Color(0xFF1E222C)
private val Active = Color(0xFF30394A)
private val Accent = Color(0xFFA9C7FF)
private val PrimaryText = Color(0xFFF2F3F7)
private val SecondaryText = Color(0xFFA7ADBA)
private val ErrorText = Color(0xFFFFB4AB)

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "LumaPlay",
        state = rememberWindowState(width = 1160.dp, height = 760.dp)
    ) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                background = Background,
                surface = Card,
                primary = Accent,
                onPrimary = Color(0xFF132033),
                onSurface = PrimaryText,
                onBackground = PrimaryText,
                error = ErrorText
            )
        ) {
            DesktopApp()
        }
    }
}

@Composable
private fun DesktopApp() {
    val catalog = remember { MinecraftCatalog() }
    val game = remember { VanillaGame(catalog.gameDirectory) }
    val authentication = remember { MicrosoftDeviceAuth() }
    val busyFlag = remember { AtomicBoolean(false) }

    var versions by remember { mutableStateOf<List<MinecraftVersion>>(emptyList()) }
    var selectedVersion by remember { mutableStateOf<String?>(null) }
    var account by remember { mutableStateOf<MinecraftAccount?>(null) }
    var page by remember { mutableStateOf("Play") }
    var status by remember { mutableStateOf("Loading Mojang version manifest…") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun runInBackground(action: () -> Unit) {
        if (!busyFlag.compareAndSet(false, true)) return
        busy = true
        error = null
        Thread({
            try {
                action()
            } catch (exception: Exception) {
                status = "Action failed"
                error = exception.message ?: exception::class.simpleName ?: "Unknown error"
            } finally {
                busy = false
                busyFlag.set(false)
            }
        }, "lumaplay-desktop-task").apply {
            isDaemon = true
            start()
        }
    }

    fun refreshVersions() {
        runInBackground {
            status = "Fetching official Minecraft versions…"
            val fetched = catalog.loadVersions()
            versions = fetched
            if (selectedVersion == null || fetched.none { it.id == selectedVersion }) {
                selectedVersion = fetched.firstOrNull { it.type == "release" }?.id ?: fetched.firstOrNull()?.id
            }
            status = "Loaded ${fetched.size} versions from Mojang"
        }
    }

    LaunchedEffect(Unit) {
        refreshVersions()
    }

    val selected = versions.firstOrNull { it.id == selectedVersion }
    val installed = selected?.let { game.isInstalled(it.id) } == true

    Row(Modifier.fillMaxSize().background(Background)) {
        Column(
            modifier = Modifier.width(248.dp).fillMaxHeight().background(Sidebar).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("LumaPlay", color = PrimaryText, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text("DESKTOP", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(20.dp))

            listOf("Play", "Versions", "Account", "Settings").forEach { destination ->
                val isSelected = page == destination
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) Active else Color.Transparent, RoundedCornerShape(14.dp))
                        .clickable { page = destination }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when (destination) {
                            "Play" -> "▶"
                            "Versions" -> "▤"
                            "Account" -> "●"
                            else -> "⚙"
                        },
                        color = if (isSelected) Accent else SecondaryText,
                        fontSize = 15.sp,
                        modifier = Modifier.width(28.dp)
                    )
                    Text(
                        destination,
                        color = if (isSelected) PrimaryText else SecondaryText,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }

            Spacer(Modifier.weight(1f))
            Surface(color = Card, shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("ACCOUNT", color = SecondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(5.dp))
                    Text(account?.name ?: "Not signed in", color = PrimaryText, fontSize = 13.sp)
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 30.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            when (page) {
                "Play" -> PlayPage(
                    selected = selected,
                    account = account,
                    installed = installed,
                    busy = busy,
                    status = status,
                    error = error,
                    onDownload = {
                        val versionId = selectedVersion
                        if (versionId != null) {
                            runInBackground {
                                status = "Installing Minecraft $versionId…"
                                game.install(versionId)
                                status = "Minecraft $versionId is ready to play"
                            }
                        }
                    },
                    onLaunch = {
                        val versionId = selectedVersion
                        val signedIn = account
                        if (versionId != null && signedIn != null) {
                            runInBackground {
                                status = "Starting Minecraft $versionId…"
                                game.launch(versionId, signedIn)
                                status = "Minecraft $versionId started"
                            }
                        }
                    },
                    onSignIn = {
                        runInBackground {
                            status = "Preparing Microsoft sign-in…"
                            account = authentication.signIn { message -> status = message }
                            status = "Signed in as ${account?.name}"
                        }
                    },
                    onRefresh = ::refreshVersions
                )

                "Versions" -> VersionsPage(
                    versions = versions,
                    selectedVersion = selectedVersion,
                    busy = busy,
                    onSelect = { selectedVersion = it }
                )

                "Account" -> AccountPage(
                    account = account,
                    busy = busy,
                    onSignIn = {
                        runInBackground {
                            status = "Preparing Microsoft sign-in…"
                            account = authentication.signIn { message -> status = message }
                            status = "Signed in as ${account?.name}"
                        }
                    },
                    onSignOut = {
                        account = null
                        status = "Signed out"
                    }
                )

                else -> SettingsPage(catalog.configFile.absolutePath, catalog.gameDirectory.absolutePath)
            }

            Spacer(Modifier.weight(1f))
            Text(
                text = error?.let { "$status — $it" } ?: status,
                color = if (error == null) SecondaryText else ErrorText,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun PlayPage(
    selected: MinecraftVersion?,
    account: MinecraftAccount?,
    installed: Boolean,
    busy: Boolean,
    status: String,
    error: String?,
    onDownload: () -> Unit,
    onLaunch: () -> Unit,
    onSignIn: () -> Unit,
    onRefresh: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            Text("Welcome to LumaPlay", color = PrimaryText, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(7.dp))
            Text("Unofficial modified version", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }

        Surface(color = Card, shape = RoundedCornerShape(20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(26.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SELECTED VERSION", color = SecondaryText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(selected?.id ?: "Loading versions…", color = PrimaryText, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text(
                        selected?.let { "${it.type.replaceFirstChar(Char::uppercase)} • ${it.releaseTime.take(10)}" }
                            ?: "Official Mojang version manifest",
                        color = SecondaryText
                    )
                }
                Text(if (installed) "INSTALLED" else "NOT INSTALLED", color = if (installed) Accent else SecondaryText, fontSize = 11.sp)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionButton(
                text = if (installed) "Reinstall version" else "Download version",
                enabled = selected != null && !busy,
                onClick = onDownload
            )
            ActionButton(
                text = "Launch game",
                enabled = installed && account != null && !busy,
                onClick = onLaunch,
                prominent = false
            )
        }

        Surface(color = Card, shape = RoundedCornerShape(18.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Microsoft account", color = PrimaryText, fontWeight = FontWeight.SemiBold)
                    Text(
                        account?.let { "${it.name} — Minecraft ownership verified" } ?: "Sign in with an account that owns Minecraft: Java Edition",
                        color = SecondaryText,
                        fontSize = 13.sp
                    )
                }
                ActionButton(
                    text = if (account == null) "Sign in" else "Signed in",
                    enabled = account == null && !busy,
                    onClick = onSignIn,
                    prominent = false
                )
            }
        }

        Surface(color = if (error == null) Color(0xFF202833) else Color(0xFF3A2425), shape = RoundedCornerShape(14.dp)) {
            Text(
                status,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                color = if (error == null) SecondaryText else ErrorText,
                fontSize = 13.sp
            )
        }
        Button(onClick = onRefresh, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent)) {
            Text("Refresh version manifest", color = Accent)
        }
    }
}

@Composable
private fun VersionsPage(
    versions: List<MinecraftVersion>,
    selectedVersion: String?,
    busy: Boolean,
    onSelect: (String) -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Minecraft versions", color = PrimaryText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Official Mojang releases and snapshots", color = SecondaryText)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(versions, key = { it.id }) { version ->
                val selected = selectedVersion == version.id
                Surface(
                    color = if (selected) Active else Card,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { onSelect(version.id) }
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(version.id, color = PrimaryText, fontWeight = FontWeight.SemiBold)
                            Text("${version.type} • ${version.releaseTime.take(10)}", color = SecondaryText, fontSize = 12.sp)
                        }
                        if (selected) Text("SELECTED", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountPage(
    account: MinecraftAccount?,
    busy: Boolean,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("Account", color = PrimaryText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Surface(color = Card, shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(account?.name ?: "No Microsoft account connected", color = PrimaryText, fontSize = 20.sp)
                Text(
                    if (account == null) {
                        "Sign in using Microsoft's device code flow. Minecraft ownership is checked before launch."
                    } else {
                        "Minecraft: Java Edition ownership verified. Session credentials are held only in memory."
                    },
                    color = SecondaryText
                )
                if (account == null) {
                    ActionButton("Sign in with Microsoft", !busy, onSignIn)
                } else {
                    ActionButton("Sign out", !busy, onSignOut, prominent = false)
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(configPath: String, gamePath: String) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("Settings", color = PrimaryText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Surface(color = Card, shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Microsoft client ID", color = PrimaryText, fontWeight = FontWeight.SemiBold)
                Text("Set LUMAPLAY_MICROSOFT_CLIENT_ID or configure microsoft.clientId in:", color = SecondaryText)
                Text(configPath, color = Accent, fontSize = 12.sp)
                Spacer(Modifier.size(4.dp))
                Text("Minecraft game directory", color = PrimaryText, fontWeight = FontWeight.SemiBold)
                Text(gamePath, color = Accent, fontSize = 12.sp)
                Text("Game files are downloaded from Mojang at runtime and are not included with LumaPlay.", color = SecondaryText)
            }
        }
    }
}

@Composable
private fun ActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    prominent: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (prominent) Accent else Active,
            contentColor = if (prominent) Color(0xFF132033) else PrimaryText,
            disabledContainerColor = Color(0xFF292D36),
            disabledContentColor = SecondaryText
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
    }
}
