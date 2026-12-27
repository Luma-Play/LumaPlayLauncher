/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.movtery.zalithlauncher.ui.screens.content

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.movtery.colorpicker.rememberColorPickerController
import com.movtery.guide.GuideSide
import com.movtery.guide.guideNode
import com.movtery.zalithlauncher.BuildConfig
import com.movtery.zalithlauncher.BuildKeys
import com.movtery.zalithlauncher.R
import com.movtery.zalithlauncher.game.account.Account
import com.movtery.zalithlauncher.game.account.AccountsManager
import com.movtery.zalithlauncher.game.version.installed.Version
import com.movtery.zalithlauncher.game.version.installed.VersionsManager
import com.movtery.zalithlauncher.setting.GameSettings
import com.movtery.zalithlauncher.setting.LauncherSettings
import com.movtery.zalithlauncher.setting.findBestRAMAllocation
import com.movtery.zalithlauncher.ui.base.BaseScreen
import com.movtery.zalithlauncher.ui.components.MarqueeText
import com.movtery.zalithlauncher.ui.guide.GuideKeys
import com.movtery.zalithlauncher.ui.screens.NestedNavKey
import com.movtery.zalithlauncher.ui.screens.NormalNavKey
import com.movtery.zalithlauncher.ui.screens.content.elements.VersionIconImage
import com.movtery.zalithlauncher.ui.screens.content.settings.CustomThemeDialog
import com.movtery.zalithlauncher.ui.theme.ColorThemeType
import com.movtery.zalithlauncher.utils.platform.getMaxMemoryForSettings
import com.movtery.zalithlauncher.viewmodel.ScreenBackStackViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val MIN_RAM_ALLOCATION = 256

/**
 * 主页快捷强调色预设
 */
private data class AccentPreset(
    val color: Color,
    @StringRes val nameRes: Int,
    val theme: ColorThemeType? = null
)

private val AccentPresets = listOf(
    AccentPreset(Color(0xFFE5E7EB), R.string.theme_color_urban_ash, ColorThemeType.URBAN_ASH),
    AccentPreset(Color(0xFF8FD3F4), R.string.home_accent_sky),
    AccentPreset(Color(0xFFB69CFF), R.string.home_accent_violet),
    AccentPreset(Color(0xFF7EE0B8), R.string.home_accent_mint),
    AccentPreset(Color(0xFFFFC66B), R.string.home_accent_amber),
    AccentPreset(Color(0xFFFF8FA3), R.string.home_accent_rose)
)

@Composable
fun LauncherScreen(
    backStackViewModel: ScreenBackStackViewModel,
    navigateToVersions: (Version) -> Unit,
    onLaunchGame: (Version?) -> Unit,
    onQuickPlayServer: (Version?, String) -> Unit,
    onOpenLink: (String) -> Unit,
    startGuideOnce: (GuideKeys.Keys) -> Unit,
    toSettingsScreen: () -> Unit = {},
    toDownloadScreen: () -> Unit = {},
    toMultiplayerScreen: () -> Unit = {},
    openFileManager: () -> Unit = {},
    onToggleTaskMenu: () -> Unit = {}
) {
    LaunchedEffect(Unit) {
        //发起新手引导
        startGuideOnce(GuideKeys.Main)
    }

    val toAccountManageScreen: () -> Unit = {
        backStackViewModel.mainScreen.navigateTo(
            screenKey = NestedNavKey.AccountManager(FirstLoginMenu.NONE),
            useClassEquality = true
        )
    }
    val toVersionManageScreen: () -> Unit = {
        backStackViewModel.mainScreen.removeAndNavigateTo(
            remove = NestedNavKey.VersionSettings::class,
            screenKey = NormalNavKey.VersionsManager
        )
    }
    val toVersionSettingsScreen: () -> Unit = {
        VersionsManager.currentVersion.value?.let { version ->
            navigateToVersions(version)
        }
    }

    BaseScreen(
        screenKey = NormalNavKey.LauncherMain,
        currentKey = backStackViewModel.mainScreen.currentKey
    ) {
        HomeScreen(
            modifier = Modifier.fillMaxSize(),
            onLaunchGame = onLaunchGame,
            toAccountManageScreen = toAccountManageScreen,
            toVersionManageScreen = toVersionManageScreen,
            toVersionSettingsScreen = toVersionSettingsScreen,
            toSettingsScreen = toSettingsScreen,
            toDownloadScreen = toDownloadScreen,
            toMultiplayerScreen = toMultiplayerScreen,
            openFileManager = openFileManager,
            onToggleTaskMenu = onToggleTaskMenu
        )
    }
}

@Composable
private fun HomeScreen(
    onLaunchGame: (Version?) -> Unit,
    toAccountManageScreen: () -> Unit,
    toVersionManageScreen: () -> Unit,
    toVersionSettingsScreen: () -> Unit,
    toSettingsScreen: () -> Unit,
    toDownloadScreen: () -> Unit,
    toMultiplayerScreen: () -> Unit,
    openFileManager: () -> Unit,
    onToggleTaskMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val account by AccountsManager.currentAccountFlow.collectAsStateWithLifecycle()
    val version by VersionsManager.currentVersion.collectAsStateWithLifecycle()
    val versions by VersionsManager.versions.collectAsStateWithLifecycle()
    val isRefreshing by VersionsManager.isRefreshing.collectAsStateWithLifecycle()

    val glowColor = MaterialTheme.colorScheme.primary

    Row(modifier = modifier) {
        HomeSidebar(
            onVersionManage = toVersionManageScreen,
            onMultiplayer = toMultiplayerScreen,
            onDownload = toDownloadScreen,
            onSettings = toSettingsScreen
        )

        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            // 中央强调色氛围光
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    glowColor.copy(alpha = 0.16f),
                                    glowColor.copy(alpha = 0.05f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.5f),
                                radius = size.maxDimension * 0.6f
                            )
                        )
                    }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 26.dp, end = 22.dp, top = 12.dp, bottom = 8.dp)
            ) {
                HomeHeader(
                    account = account,
                    onAccountClick = toAccountManageScreen,
                    onOpenFileManager = openFileManager,
                    onToggleTaskMenu = onToggleTaskMenu
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 660.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(88.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            VersionSelectorCard(
                                modifier = Modifier.weight(1f),
                                version = version,
                                versions = versions,
                                isRefreshing = isRefreshing,
                                onLaunchGame = onLaunchGame,
                                toVersionManageScreen = toVersionManageScreen,
                                toVersionSettingsScreen = toVersionSettingsScreen
                            )
                            PlayButton(
                                modifier = Modifier
                                    .width(176.dp)
                                    .height(84.dp),
                                ready = version != null,
                                onClick = {
                                    val current = version
                                    if (current != null) {
                                        onLaunchGame(current)
                                    } else {
                                        toVersionManageScreen()
                                    }
                                }
                            )
                        }

                        QuickTunePanel(modifier = Modifier.fillMaxWidth())
                    }
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (BuildConfig.DEBUG) {
                        DebugBuildBadge()
                    }
                }
            }

            SparkleDecorations(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 26.dp, bottom = 14.dp)
            )
        }
    }
}

@Composable
private fun HomeHeader(
    account: Account?,
    onAccountClick: () -> Unit,
    onOpenFileManager: () -> Unit,
    onToggleTaskMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = BuildKeys.LAUNCHER_NAME,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Spacer(modifier = Modifier.weight(1f))
        HeaderIconButton(
            icon = R.drawable.ic_assignment_filled,
            contentDescription = stringResource(R.string.main_task_menu),
            onClick = onToggleTaskMenu
        )
        HeaderIconButton(
            icon = R.drawable.ic_folder_filled,
            contentDescription = stringResource(R.string.home_file_manager),
            onClick = onOpenFileManager
        )
        Spacer(modifier = Modifier.width(4.dp))
        AccountStatusPill(
            account = account,
            onClick = onAccountClick
        )
    }
}

@Composable
private fun HeaderIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(
        modifier = Modifier.size(38.dp),
        onClick = onClick
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AccountStatusPill(
    account: Account?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillShape = RoundedCornerShape(50)
    val dotColor = if (account != null) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    }

    Surface(
        onClick = onClick,
        modifier = modifier.guideNode(
            key = GuideKeys.Main.Step.Account,
            holeShape = pillShape,
            preferSide = GuideSide.Below
        ),
        shape = pillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = account?.username ?: stringResource(R.string.home_status_offline),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HomeSidebar(
    onVersionManage: () -> Unit,
    onMultiplayer: () -> Unit,
    onDownload: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(64.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.72f))
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.85f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_play_arrow_filled),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onPrimary
            )
            Icon(
                painter = painterResource(R.drawable.ic_star_filled),
                contentDescription = null,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .size(9.dp),
                tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))

        SidebarButton(
            icon = R.drawable.ic_home_filled,
            contentDescription = stringResource(R.string.home_nav_home),
            selected = true,
            onClick = {}
        )
        SidebarButton(
            icon = R.drawable.ic_videogame_asset_outlined,
            contentDescription = stringResource(R.string.page_title_version_list),
            onClick = onVersionManage
        )
        SidebarButton(
            icon = R.drawable.ic_group_filled,
            contentDescription = stringResource(R.string.terracotta),
            onClick = onMultiplayer
        )
        SidebarButton(
            icon = R.drawable.ic_music_note,
            contentDescription = stringResource(R.string.generic_download),
            onClick = onDownload
        )

        Spacer(modifier = Modifier.weight(1f))

        SidebarButton(
            icon = R.drawable.ic_settings_filled,
            contentDescription = stringResource(R.string.generic_setting),
            onClick = onSettings
        )
    }
}

@Composable
private fun SidebarButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    selected: Boolean = false
) {
    val shape = RoundedCornerShape(14.dp)
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 44.dp)
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent
            )
            .then(
                if (selected) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        shape = shape
                    )
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            modifier = Modifier.size(22.dp),
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = contentColor
        )
    }
}

@Composable
private fun VersionSelectorCard(
    version: Version?,
    versions: List<Version>,
    isRefreshing: Boolean,
    onLaunchGame: (Version?) -> Unit,
    toVersionManageScreen: () -> Unit,
    toVersionSettingsScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    var showVersionList by remember { mutableStateOf(false) }
    val isValid = remember(version) { version?.isValid() == true }
    val versionSummary = remember(version, isValid) {
        if (version != null && isValid) {
            runCatching { version.getVersionSummary() }.getOrDefault("")
        } else {
            ""
        }
    }

    Box(modifier = modifier.fillMaxHeight()) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .guideNode(
                    key = GuideKeys.Main.Step.VersionList,
                    holeShape = shape
                ),
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)),
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .combinedClickable(
                        role = Role.Button,
                        onClick = {
                            if (versions.isEmpty()) {
                                toVersionManageScreen()
                            } else {
                                showVersionList = true
                            }
                        },
                        onLongClick = toVersionManageScreen
                    )
                    .padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (version != null) {
                        VersionIconImage(
                            version = version,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(3.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_add_box_outlined),
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    MarqueeText(
                        text = version?.getVersionName() ?: stringResource(R.string.versions_manage_no_versions),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (isRefreshing) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .width(96.dp)
                                .height(4.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                        )
                    } else {
                        MarqueeText(
                            text = when {
                                version == null -> stringResource(R.string.home_version_empty_hint)
                                !isValid -> stringResource(R.string.home_version_card_inaccessible)
                                versionSummary.isNotEmpty() -> versionSummary
                                else -> stringResource(R.string.home_version_no_summary)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    modifier = Modifier.size(36.dp),
                    onClick = {
                        if (version != null) {
                            toVersionSettingsScreen()
                        } else {
                            toVersionManageScreen()
                        }
                    }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings_filled),
                        contentDescription = stringResource(R.string.versions_manage_settings),
                        modifier = Modifier.size(19.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Icon(
                    painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DropdownMenu(
            expanded = showVersionList && versions.isNotEmpty(),
            onDismissRequest = { showVersionList = false },
            modifier = Modifier.width(340.dp),
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            versions.forEach { item ->
                val itemValid = remember(item) { item.isValid() }
                val itemSummary = remember(item, itemValid) {
                    if (itemValid) {
                        runCatching { item.getVersionSummary() }.getOrDefault("")
                    } else {
                        ""
                    }
                }

                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            VersionIconImage(
                                version = item,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                MarqueeText(
                                    text = item.getVersionName(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (item == version) FontWeight.Bold else FontWeight.Medium
                                )
                                if (itemSummary.isNotEmpty()) {
                                    MarqueeText(
                                        text = itemSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                showVersionList = false
                                onLaunchGame(item)
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_play_arrow_filled),
                                contentDescription = stringResource(R.string.main_launch_game),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    onClick = {
                        if (item != version) {
                            VersionsManager.saveVersion(item)
                        }
                        showVersionList = false
                    }
                )
            }

            if (versions.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                )
            }

            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.page_title_version_manage),
                        style = MaterialTheme.typography.labelLarge
                    )
                },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings_filled),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = {
                    showVersionList = false
                    toVersionManageScreen()
                }
            )
        }
    }
}

@Composable
private fun PlayButton(
    ready: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(50)
    Button(
        modifier = modifier,
        onClick = onClick,
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (ready) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
            },
            contentColor = if (ready) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp,
            focusedElevation = 0.dp,
            hoveredElevation = 0.dp,
            disabledElevation = 0.dp
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_play_arrow_filled),
            contentDescription = null,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = stringResource(R.string.home_play),
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.2.sp
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun QuickTunePanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var maxRam by remember(context) { mutableIntStateOf(512) }
    var fallbackRam by remember(context) { mutableIntStateOf(MIN_RAM_ALLOCATION) }
    LaunchedEffect(context) {
        withContext(Dispatchers.IO) {
            val computedMax = getMaxMemoryForSettings(context).coerceAtLeast(512)
            val computedFallback = findBestRAMAllocation(context)
            maxRam = computedMax.coerceAtLeast(512)
            fallbackRam = computedFallback.coerceAtLeast(MIN_RAM_ALLOCATION)
        }
    }
    val savedRam = GameSettings.ramAllocation.state
    val actualRam = (savedRam ?: fallbackRam).coerceIn(MIN_RAM_ALLOCATION, maxRam)
    var ramPreview by remember { mutableIntStateOf(actualRam) }
    LaunchedEffect(actualRam) {
        if (ramPreview != actualRam) {
            ramPreview = actualRam
        }
    }

    val currentTheme = LauncherSettings.launcherColorTheme.state
    val customColorArgb = LauncherSettings.launcherCustomColor.state
    var showCustomDialog by remember { mutableStateOf(false) }

    val shape = RoundedCornerShape(22.dp)
    val accent = MaterialTheme.colorScheme.primary

    Surface(
        modifier = modifier.guideNode(
            key = GuideKeys.Main.Step.QuickTune,
            holeShape = shape,
            preferSide = GuideSide.Above
        ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AccentPresets.forEach { preset ->
                val presetTheme = preset.theme
                val selected = when {
                    presetTheme != null -> currentTheme == presetTheme
                    currentTheme == ColorThemeType.CUSTOM -> customColorArgb == preset.color.toArgb()
                    else -> false
                }
                AccentSwatch(
                    preset = preset,
                    selected = selected,
                    onClick = {
                        if (presetTheme != null) {
                            LauncherSettings.launcherColorTheme.save(presetTheme)
                        } else {
                            LauncherSettings.launcherCustomColor.save(preset.color.toArgb())
                            LauncherSettings.launcherColorTheme.save(ColorThemeType.CUSTOM)
                        }
                    }
                )
            }

            val customSelected = currentTheme == ColorThemeType.CUSTOM &&
                    AccentPresets.none { it.theme == null && it.color.toArgb() == customColorArgb }
            CustomColorSwatch(
                selected = customSelected,
                onClick = { showCustomDialog = true }
            )

            Box(
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .width(1.dp)
                    .height(26.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
            )

            Text(
                text = stringResource(R.string.home_ram_label),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            Slider(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp),
                value = ramPreview.toFloat(),
                onValueChange = { value ->
                    ramPreview = value.roundToInt().coerceIn(MIN_RAM_ALLOCATION, maxRam)
                },
                valueRange = MIN_RAM_ALLOCATION.toFloat()..maxRam.toFloat(),
                onValueChangeFinished = {
                    if (ramPreview != actualRam || savedRam == null) {
                        GameSettings.ramAllocation.save(ramPreview)
                    }
                },
                colors = SliderDefaults.colors(
                    thumbColor = accent,
                    activeTrackColor = accent,
                    inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent
                )
            )

            Text(
                text = stringResource(R.string.home_ram_value, ramPreview),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 62.dp)
            )
        }
    }

    if (showCustomDialog) {
        var tempColor by remember {
            mutableStateOf(Color(LauncherSettings.launcherCustomColor.getValue()))
        }
        val originalStyle = remember { LauncherSettings.launcherCustomPaletteStyle.getValue() }
        var paletteStyle by remember { mutableStateOf(originalStyle) }
        val colorController = rememberColorPickerController(initialColor = tempColor)
        val currentColor by colorController.color

        CustomThemeDialog(
            colorController = colorController,
            paletteStyle = paletteStyle,
            onPaletteStyleChange = { style ->
                paletteStyle = style
                LauncherSettings.launcherCustomPaletteStyle.updateState(style)
            },
            onChangeFinished = {
                LauncherSettings.launcherCustomColor.updateState(currentColor.toArgb())
            },
            onCancel = {
                LauncherSettings.launcherCustomColor.updateState(colorController.getOriginalColor().toArgb())
                LauncherSettings.launcherCustomPaletteStyle.updateState(originalStyle)
                showCustomDialog = false
            },
            onConfirm = { selectedColor ->
                LauncherSettings.launcherCustomColor.save(selectedColor.toArgb())
                LauncherSettings.launcherCustomPaletteStyle.save(paletteStyle)
                LauncherSettings.launcherColorTheme.save(ColorThemeType.CUSTOM)
                showCustomDialog = false
            }
        )
    }
}

@Composable
private fun AccentSwatch(
    preset: AccentPreset,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = CircleShape
    val ringColor = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent
    val description = stringResource(preset.nameRes)

    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .border(width = 2.dp, color = ringColor, shape = shape)
                .padding(3.dp)
                .clip(shape)
                .background(preset.color)
        )
    }
}

@Composable
private fun CustomColorSwatch(
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = CircleShape
    val description = stringResource(R.string.home_custom_color)

    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(shape)
                .background(
                    Brush.sweepGradient(
                        listOf(
                            Color(0xFFFF6B6B),
                            Color(0xFFFFD166),
                            Color(0xFF7EE0B8),
                            Color(0xFF8FD3F4),
                            Color(0xFFB69CFF),
                            Color(0xFFFF6B6B)
                        )
                    )
                )
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)
                    },
                    shape = shape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = Color(0xFF111318)
            )
        }
    }
}

@Composable
private fun SparkleDecorations(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.tertiary

    Box(modifier = modifier.size(78.dp)) {
        Icon(
            painter = painterResource(R.drawable.ic_star_filled),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-4).dp, y = (-2).dp)
                .size(22.dp)
                .alpha(0.85f),
            tint = accent
        )
        Icon(
            painter = painterResource(R.drawable.ic_star_filled),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-28).dp, y = (-18).dp)
                .size(11.dp)
                .alpha(0.55f),
            tint = accent
        )
        Icon(
            painter = painterResource(R.drawable.ic_star_filled),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-12).dp, y = (-34).dp)
                .size(8.dp)
                .alpha(0.45f),
            tint = secondary
        )
        Icon(
            painter = painterResource(R.drawable.ic_star_filled),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 8.dp, y = 10.dp)
                .size(7.dp)
                .alpha(0.4f),
            tint = accent
        )
    }
}

@Composable
private fun DebugBuildBadge() {
    var showDialog by remember { mutableStateOf(false) }

    Surface(
        onClick = { showDialog = true },
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_warning_filled),
                contentDescription = null,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = stringResource(R.string.home_debug_badge),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(R.string.generic_got_it))
                }
            },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_warning_filled),
                    contentDescription = null
                )
            },
            title = {
                Text(text = stringResource(R.string.generic_warning))
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.launcher_version_debug_warning, BuildKeys.LAUNCHER_NAME)
                    )
                    Text(
                        text = stringResource(R.string.launcher_version_debug_warning_cant_close),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
}
