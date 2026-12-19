package com.scd.android

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.scd.android.res.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private enum class IosSec { Root, Account, Look, Advanced, Equalizer, Playback, Storage, Links, Import, Spotify, YouTube, Yandex, Auto, Network, About, Logs, Presence }

@Composable
actual fun SettingsScreen(
    username: String?,
    avatar: String?,
    onBack: () -> Unit,
    onLogout: () -> Unit,
    visualExtras: @Composable () -> Unit,
    accountExtras: @Composable () -> Unit,
) {
    val p = LocalGlass.current
    var sec by androidx.compose.runtime.saveable.rememberSaveable(
        stateSaver = androidx.compose.runtime.saveable.Saver<IosSec, String>({ it.name }, { IosSec.valueOf(it) }),
    ) { mutableStateOf(IosSec.Root) }
    var networkFromAccount by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    if (showQr) LinkQrDialog(push = true, onDismiss = { showQr = false })
    val pages = listOf(
        SettingsPage(IosSec.Account, stringResource(Res.string.tab_account), username ?: stringResource(Res.string.account_signed_in), painterResource(Res.drawable.ic_user), 0),
        SettingsPage(IosSec.Look, stringResource(Res.string.tab_visual), listOf(stringResource(Res.string.theme), stringResource(Res.string.background_image), stringResource(Res.string.language)).joinToString(" · "), painterResource(Res.drawable.ic_music), 0),
        SettingsPage(IosSec.Advanced, stringResource(Res.string.tab_advanced), stringResource(Res.string.settings_advanced_sub), painterResource(Res.drawable.ic_settings), 0, IosSec.Look),
        SettingsPage(IosSec.Playback, stringResource(Res.string.widget_small), stringResource(Res.string.stream_tags), painterResource(Res.drawable.ic_play), 1),
        SettingsPage(IosSec.Equalizer, stringResource(Res.string.equalizer), stringResource(Res.string.eq_sub), painterResource(Res.drawable.ic_equalizer), 1),
        SettingsPage(IosSec.Storage, stringResource(Res.string.tab_storage), stringResource(Res.string.settings_storage_sub), painterResource(Res.drawable.ic_download), 1),
        SettingsPage(IosSec.Import, stringResource(Res.string.import_title), stringResource(Res.string.import_sub), painterResource(Res.drawable.ic_playlist_import), 1),
        SettingsPage(IosSec.Auto, stringResource(Res.string.car_section), stringResource(Res.string.car_section_sub), painterResource(Res.drawable.ic_play), 1),
        SettingsPage(IosSec.Network, stringResource(Res.string.relay_section), stringResource(Res.string.relay_section_sub), painterResource(Res.drawable.ic_globe), 2),
        SettingsPage(IosSec.Links, stringResource(Res.string.tab_star), stringResource(Res.string.settings_links_sub), painterResource(Res.drawable.ic_share), 2),
        SettingsPage(IosSec.About, stringResource(Res.string.tab_about), stringResource(Res.string.settings_system_sub), painterResource(Res.drawable.ic_settings), 2),
        SettingsPage(IosSec.Logs, stringResource(Res.string.tab_logs), stringResource(Res.string.settings_logs_sub), painterResource(Res.drawable.ic_history), 2),
        SettingsPage(IosSec.Presence, "Discord Rich Presence", stringResource(Res.string.presence_summary), painterResource(Res.drawable.ic_discord), 0, IosSec.Account),
        SettingsPage(IosSec.Spotify, stringResource(Res.string.import_sp_title), "", painterResource(Res.drawable.ic_playlist_import), 1, IosSec.Import),
        SettingsPage(IosSec.YouTube, stringResource(Res.string.import_yt_section), "", painterResource(Res.drawable.ic_playlist_import), 1, IosSec.Import),
        SettingsPage(IosSec.Yandex, stringResource(Res.string.import_src_yandex), "", painterResource(Res.drawable.ic_playlist_import), 1, IosSec.Import),
    )
    SettingsDirectory(pages, IosSec.Root, sec, { networkFromAccount = false; sec = it }, features = { iosSettingsFeatures(it) }, modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars),
        bottom = 120.dp, header = { title, wide ->
            SettingsDirectoryHeader(title, back = {
                val parent = if (sec == IosSec.Network && networkFromAccount) IosSec.Account else pages.firstOrNull { it.id == sec }?.parent
                if (parent != null) sec = parent else if (wide || sec == IosSec.Root) onBack() else sec = IosSec.Root
            })
        }) { current ->
            when (current) {
                IosSec.Root -> Unit
                IosSec.Account -> {
                    Panel {
                        if (!username.isNullOrBlank() || avatar != null) Row(Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Artwork(avatar, Modifier.size(44.dp).clip(CircleShape), corner = 22.dp)
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(username.orEmpty(), style = GlassType.rowTitle, color = p.text, modifier = Modifier.weight(1f, fill = false),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (Prefs.star) StarBadge()
                                }
                                AccountSubtitle()
                            }
                        }
                        val context = LocalAppContext.current
                        DiscordIdentity()
                        ExtendedAccessRow { openLink(context, it) }
                        AccountSyncHelp { openLink(context, AccountSyncStatus.GUIDE) }
                        IosRow(Res.drawable.ic_discord, "Discord Rich Presence", stringResource(Res.string.presence_summary)) { sec = IosSec.Presence }
                        IosRow(Res.drawable.ic_share, stringResource(Res.string.link_share_title)) { showQr = true }
                        IosRow(Res.drawable.ic_globe, stringResource(Res.string.relay_section), stringResource(Res.string.relay_section_sub)) {
                            networkFromAccount = true
                            sec = IosSec.Network
                        }
                        BlockedArtistsRow()
                        accountExtras()
                        IosRow(Res.drawable.ic_power, stringResource(Res.string.logout)) { onLogout() }
                    }
                }
                IosSec.Look -> {
                    Panel {
                        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp)) { visualExtras() }
                        Label(stringResource(Res.string.theme))
                        Box(Modifier.padding(horizontal = 12.dp)) {
                            SettingsScheme(listOf("system" to stringResource(Res.string.theme_system), "dark" to stringResource(Res.string.theme_dark),
                                "light" to stringResource(Res.string.theme_light)), Prefs.theme, Prefs::setThemeMode)
                        }
                        Label(stringResource(Res.string.accent_color))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AccentPalette.colors.forEach { c ->
                                val selected = Prefs.accent == c
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(c))
                                        .border(if (selected) 3.dp else 0.dp, p.text, CircleShape)
                                        .clickable { Prefs.changeAccent(c) },
                                )
                            }
                        }
                        Label(stringResource(Res.string.background_color))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val options = listOf(0 to 0) + BackgroundPalette.solids.map { it to 0 }
                            options.forEach { (a, b) ->
                                val selected = Prefs.bgColor1 == a && Prefs.bgColor2 == b
                                val fill = when {
                                    a == 0 -> Brush.linearGradient(listOf(p.bg, p.bg))
                                    b == 0 -> Brush.linearGradient(listOf(Color(a), Color(a)))
                                    else -> Brush.linearGradient(listOf(Color(a), Color(b)))
                                }
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(fill)
                                        .border(if (selected) 3.dp else 1.dp, if (selected) p.accent else p.border, CircleShape)
                                        .clickable { Prefs.changeBackgroundColors(a, b) },
                                )
                            }
                        }
                        LanguageOptions()
                        IosRow(Res.drawable.ic_settings, stringResource(Res.string.tab_advanced)) { sec = IosSec.Advanced }
                    }
                    Panel {
                        val clipNotice = stringResource(Res.string.offline_clips_loading)
                        Toggle(stringResource(Res.string.video_artwork), "", Prefs.videoArtwork) { on ->
                            Prefs.changeVideoArtwork(on)
                            if (on) Toasts.show(clipNotice)
                        }
                        if (Prefs.videoArtwork) Column(Modifier.padding(horizontal = 12.dp)) { VideoPlacement() }
                        if (Prefs.videoArtwork) Toggle(stringResource(Res.string.lyrics_video_background), "", Prefs.lyricsVideo, Prefs::changeLyricsVideo)
                        if (Prefs.videoArtwork) VideoKindSettings(Modifier.padding(horizontal = 16.dp))
                        Toggle(stringResource(Res.string.immersive_artwork), stringResource(Res.string.immersive_artwork_hint), Prefs.immersiveArtwork) { Prefs.changeImmersiveArtwork(it) }
                        if (Prefs.immersiveArtwork) Column(Modifier.padding(horizontal = 16.dp)) { ImmersiveZoomControl(108) }
                        Toggle(stringResource(Res.string.hide_title_artists), stringResource(Res.string.hide_title_artists_hint), Prefs.hideTitleArtists) { Prefs.changeHideTitleArtists(it) }
                    }
                    Panel {
                        Column(Modifier.padding(12.dp)) { LyricsHighlightChoice() }
                    }
                    AppearanceOptions()
                    BackgroundPanel()
                }
                IosSec.Advanced -> AdvancedOptions()
                IosSec.Equalizer -> {
                    Panel {
                        Column(Modifier.padding(14.dp)) { GlassEqualizer(onClose = null) }
                    }
                    Panel {
                        SpeedPitchPanel(Modifier.padding(14.dp))
                    }
                }
                IosSec.Playback -> {
                    QualitySettingsPanel()
                    Panel {
                        Toggle(stringResource(Res.string.stream_tags), "", Prefs.streamTags, Prefs::changeStreamTags)
                    }
                    Panel {
                        Toggle(stringResource(Res.string.haptics), stringResource(Res.string.haptics_hint), Prefs.haptics) { Prefs.changeHaptics(it) }
                        Toggle(stringResource(Res.string.anon_fallback), stringResource(Res.string.anon_fallback_hint), Prefs.anonFallback) { Prefs.changeAnonFallback(it) }
                    }
                }
                IosSec.Import -> IosImportScreen({ sec = IosSec.Spotify }, { sec = IosSec.YouTube }, { sec = IosSec.Yandex })
                IosSec.Spotify -> IosSpotifyAccount()
                IosSec.YouTube -> IosYouTubeAccount { sec = IosSec.Import }
                IosSec.Yandex -> IosYandexAccount()
                IosSec.Auto -> CarOptions()
                IosSec.Storage -> {
                    StorageOptions()
                }
                IosSec.Presence -> Panel { DiscordPresenceSettings() }
                IosSec.Network -> NetworkPanel()
                IosSec.Links -> Panel {
                    val context = LocalAppContext.current
                    IosRow(Res.drawable.ic_warning, stringResource(Res.string.errors_guide)) { openLink(context, "https://docs.getsoundcloud.app/fix/errors") }
                    IosRow(Res.drawable.ic_soundcloud, stringResource(Res.string.website_link)) { openLink(context, "https://getsoundcloud.app/") }
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                    IosRow(Res.drawable.ic_discord, "Discord") { openLink(context, "https://discord.gg/Au3ebtfYu3") }
                    IosRow(Res.drawable.ic_telegram, "Telegram") { openLink(context, "https://t.me/soundcloud_desktop") }
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                    IosRow(Res.drawable.ic_github_android, "Android · GitHub") { openLink(context, "https://github.com/okeydw/SoundCloud-Android") }
                    IosRow(Res.drawable.ic_github_ios, "iOS · GitHub") { openLink(context, "https://github.com/okeydw/SoundCloud-IOS") }
                    IosRow(Res.drawable.ic_github_desktop, "Desktop · GitHub") { openLink(context, "https://github.com/zxcloli666/SoundCloud-Desktop") }
                }
                IosSec.About -> AboutPanel()
                IosSec.Logs -> LogsPanel()
            }
    }
}

@Composable
internal fun Panel(content: @Composable () -> Unit) {
    SettingsCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp)) { content() }
}

@Composable
internal fun Label(text: String) {
    val p = LocalGlass.current
    Text(text.uppercase(), style = GlassType.eyebrow, color = p.text3, modifier = Modifier.settingsAnchor(text).padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
}

@Composable
internal fun IosRow(icon: DrawableResource, title: String, subtitle: String? = null, onClick: () -> Unit) =
    SettingsActionRow(painterResource(icon), title, subtitle.orEmpty(), onClick)

@Composable
internal fun Choice(title: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalGlass.current
    Row(Modifier.fillMaxWidth().pressable(onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = GlassType.rowTitle, color = p.text, modifier = Modifier.weight(1f))
        if (selected) Icon(painterResource(Res.drawable.ic_check), null, tint = p.accent, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun Toggle(title: String, hint: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Box(Modifier.padding(horizontal = 8.dp)) {
        SettingsToggle(title, hint, value) { Haptics.tap(); onChange(it) }
    }
}

@Composable
private fun NetworkPanel() {
    val p = LocalGlass.current
    val scope = rememberCoroutineScope()
    var loginOpen by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var reachable by remember { mutableStateOf<Boolean?>(null) }
    if (loginOpen) {
        val title = stringResource(Res.string.direct_soundcloud_login)
        val cancel = stringResource(Res.string.cancel)
        DisposableEffect(Unit) {
            val sheet = WebLoginSheet(title, title, cancel) { loginOpen = false }
            var completed = false
            sheet.onPage = { url ->
                val host = url?.let(WebUrl::parse)?.host?.lowercase()
                if (!completed && (host == "soundcloud.com" || host?.endsWith(".soundcloud.com") == true)) {
                    sheet.soundCloudOAuthToken { token ->
                        if (!completed && !token.isNullOrBlank()) {
                            completed = true
                            Prefs.changeScWebToken(token)
                            loginOpen = false
                            sheet.close()
                        }
                    }
                }
            }
            sheet.open("https://soundcloud.com/signin")
            onDispose { sheet.close() }
        }
    }
    Panel {
        Label(stringResource(Res.string.connection_mode))
        Text(stringResource(Res.string.connection_mode_hint), style = GlassType.small, color = p.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        Choice(stringResource(Res.string.connection_mode_direct), Prefs.directSoundCloud) {
            Prefs.changeDirectSoundCloud(true)
            reachable = null
        }
        Choice(stringResource(Res.string.connection_mode_relay), !Prefs.directSoundCloud) {
            Prefs.changeDirectSoundCloud(false)
            reachable = null
            scope.launch { runCatching { Endpoints.probeAll() } }
        }
    }
    if (Prefs.directSoundCloud) {
        Panel {
            val hasToken = Prefs.scWebToken.isNotBlank()
            IosRow(
                if (hasToken) Res.drawable.ic_power else Res.drawable.ic_soundcloud,
                stringResource(if (hasToken) Res.string.direct_soundcloud_logout else Res.string.direct_soundcloud_login),
                stringResource(if (hasToken) Res.string.direct_soundcloud_logged_in else Res.string.direct_soundcloud_login_required),
            ) {
                if (hasToken) Prefs.changeScWebToken("") else loginOpen = true
            }
            if (checking) {
                CircularProgressIndicator(Modifier.padding(12.dp))
            } else {
                IosRow(Res.drawable.ic_refresh, stringResource(Res.string.relay_measure)) {
                    scope.launch {
                        checking = true
                        try { reachable = Api.healthOk() } finally { checking = false }
                    }
                }
                reachable?.let {
                    Hint(stringResource(if (it) Res.string.direct_soundcloud_connected else Res.string.direct_soundcloud_unavailable))
                }
            }
        }
    } else {
        Panel {
            if (Prefs.star) {
                Label(stringResource(Res.string.api_server))
                Choice(stringResource(Res.string.api_server_main), !Prefs.apiStar) { Prefs.changeApiStar(false) }
                Choice(stringResource(Res.string.api_server_star), Prefs.apiStar) { Prefs.changeApiStar(true) }
            }
            Toggle(stringResource(Res.string.storage_first), stringResource(Res.string.storage_first_hint), Prefs.storageFirst) { Prefs.changeStorageFirst(it) }
        }
        Panel {
            Text(stringResource(Res.string.relay_hint), style = GlassType.small, color = p.text2, modifier = Modifier.padding(16.dp))
            NetworkNodes(showStorage = true)
        }
    }
}

@Composable
private fun AboutPanel() {
    DiagnosticsOptions()
    val p = LocalGlass.current
    val context = LocalAppContext.current
    val scope = rememberCoroutineScope()
    Panel {
        Text(
            stringResource(Res.string.version, appVersionName(context) ?: "?"),
            style = GlassType.rowTitle,
            color = p.text,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        IosRow(Res.drawable.ic_comment, stringResource(Res.string.support_app_ios), stringResource(Res.string.support_app_sub)) {
            scope.launch { openLink(context, SupportLinks.APP_ISSUES) }
        }
        IosRow(Res.drawable.ic_globe, stringResource(Res.string.support_discord)) { openLink(context, SupportLinks.APP_DISCORD) }
    }
}

@Composable
private fun LogsPanel() {
    val p = LocalGlass.current
    val context = LocalAppContext.current
    Panel {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            IosRow(Res.drawable.ic_share, stringResource(Res.string.logs_copy)) { copyText(context, Logs.dump()) }
        }
        val lines = Logs.lines.take(200)
        if (lines.isEmpty()) {
            Text(stringResource(Res.string.logs_empty), style = GlassType.small, color = p.text2, modifier = Modifier.padding(16.dp))
        } else {
            lines.forEach { Text(it, style = GlassType.mono, color = p.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
        }
    }
}

@Composable
actual fun SettingsLink(icon: DrawableResource, title: String, subtitle: String, onClick: () -> Unit) = IosRow(icon, title, subtitle, onClick)

@Composable
internal fun Hint(text: String) {
    Text(text, style = GlassType.small, color = LocalGlass.current.text2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
}

@Composable
private fun BackgroundPanel() {
    val p = LocalGlass.current
    val failed = stringResource(Res.string.background_failed)
    Panel {
        Label(stringResource(Res.string.background_image))
        Hint(stringResource(Res.string.background_image_hint))
        Prefs.backgroundImage?.let { path ->
            Artwork("file://$path", Modifier.fillMaxWidth().height(150.dp).padding(12.dp), corner = 14.dp)
        }
        if (IosImages.busy) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp), color = p.accent)
        } else {
            IosRow(Res.drawable.ic_music, stringResource(if (Prefs.backgroundImage == null) Res.string.background_choose else Res.string.background_replace)) {
                IosImages.pick(IosBackground::set) { Toasts.show(failed) }
            }
            if (Prefs.backgroundImage != null) {
                IosRow(Res.drawable.ic_trash, stringResource(Res.string.background_remove)) { IosBackground.clear() }
            }
        }
        if (Prefs.backgroundImage != null) {
            Toggle(stringResource(Res.string.background_blur), stringResource(Res.string.background_blur_hint), Prefs.backgroundBlur) { Prefs.changeBackgroundBlur(it) }
            if (Prefs.backgroundBlur && BlurSupport.available) {
                Label(stringResource(Res.string.background_blur_amount))
                androidx.compose.material3.Slider(Prefs.backgroundBlurRadius, { Prefs.changeBackgroundBlurRadius(it) }, Modifier.padding(horizontal = 16.dp), valueRange = 0f..60f)
            }
            Label(stringResource(Res.string.background_dim))
            androidx.compose.material3.Slider(Prefs.backgroundDim, { Prefs.changeBackgroundDim(it) }, Modifier.padding(horizontal = 16.dp), valueRange = 0f..0.95f)
        }
    }
}

@Composable
internal fun StoragePanel() {
    val p = LocalGlass.current
    Label(stringResource(Res.string.integrity_check))
    Hint(stringResource(Res.string.integrity_hint))
    if (IosIntegrity.running) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), color = p.accent)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(Res.string.integrity_progress, IosIntegrity.done, IosIntegrity.total), color = p.text, style = GlassType.small)
        }
        IosRow(Res.drawable.ic_clear, stringResource(Res.string.cancel)) { IosIntegrity.cancel() }
    } else {
        IosRow(Res.drawable.ic_refresh, stringResource(Res.string.integrity_check)) { IosIntegrity.start() }
    }
    if (IosIntegrity.failed) Hint(stringResource(Res.string.integrity_failed))
    IosIntegrity.report?.let { report ->
        Hint(stringResource(Res.string.integrity_result, report.checked, report.repaired, report.remaining))
    }
}

@Composable
private fun iosSettingsFeatures(page: IosSec): List<SettingsFeature> = when (page) {
    IosSec.Account -> listOf(
        SettingsFeature(stringResource(Res.string.sc_extended)),
        SettingsFeature(stringResource(Res.string.account_sync_title), stringResource(Res.string.account_sync_hint)),
        SettingsFeature(stringResource(Res.string.link_share_title)),
        SettingsFeature(stringResource(Res.string.blocked_title)),
        SettingsFeature(stringResource(Res.string.disliked)),
        SettingsFeature(stringResource(Res.string.logout)),
    )
    IosSec.Presence -> listOf(
        SettingsFeature(stringResource(Res.string.presence_show)),
        SettingsFeature(stringResource(Res.string.presence_headline)),
        SettingsFeature(stringResource(Res.string.presence_lyrics)),
        SettingsFeature(stringResource(Res.string.presence_pause)),
        SettingsFeature(stringResource(Res.string.presence_button)),
    )
    IosSec.Look -> listOf(
        SettingsFeature(stringResource(Res.string.lyrics_highlight)),
        SettingsFeature(stringResource(Res.string.video_position), anchor = stringResource(Res.string.video_artwork)),
        SettingsFeature(stringResource(Res.string.theme)),
        SettingsFeature(stringResource(Res.string.accent_color)),
        SettingsFeature(stringResource(Res.string.background_color)),
        SettingsFeature(stringResource(Res.string.video_artwork), "video artwork видео"),
        SettingsFeature(stringResource(Res.string.cover_video_order), listOf(stringResource(Res.string.cover_video_clip), stringResource(Res.string.cover_video_loop), stringResource(Res.string.cover_video_generated)).joinToString(" "), anchor = stringResource(if (Prefs.videoArtwork) Res.string.cover_video_order else Res.string.video_artwork)),
        SettingsFeature(stringResource(Res.string.lyrics_video_background), anchor = if (Prefs.videoArtwork) stringResource(Res.string.lyrics_video_background) else stringResource(Res.string.video_artwork)),
        SettingsFeature(stringResource(Res.string.immersive_artwork), stringResource(Res.string.immersive_artwork_hint) + " immersive иммерсивный иммерсив обложка"),
        SettingsFeature(stringResource(Res.string.immersive_zoom), "immersive zoom иммерсив масштаб", anchor = if (Prefs.immersiveArtwork) stringResource(Res.string.immersive_zoom) else stringResource(Res.string.immersive_artwork)),
        SettingsFeature(stringResource(Res.string.hide_title_artists), stringResource(Res.string.hide_title_artists_hint)),
        SettingsFeature(stringResource(Res.string.language)),
        SettingsFeature(stringResource(Res.string.icon_title), "launcher icon значок"),
        SettingsFeature(stringResource(Res.string.text_color), stringResource(Res.string.text_color_hint)),
        SettingsFeature(stringResource(Res.string.header_alpha)),
        SettingsFeature(stringResource(Res.string.footer_alpha)),
        SettingsFeature(stringResource(Res.string.theme_font), stringResource(Res.string.theme_font_hint)),
        SettingsFeature(stringResource(Res.string.theme_share), stringResource(Res.string.theme_share_hint)),
        SettingsFeature(stringResource(Res.string.theme_import)),
        SettingsFeature(stringResource(Res.string.theme_export)),
        SettingsFeature(stringResource(Res.string.background_image), stringResource(Res.string.background_image_hint)),
        SettingsFeature(stringResource(Res.string.background_blur), stringResource(Res.string.background_blur_hint), anchor = stringResource(Res.string.background_image)),
        SettingsFeature(stringResource(Res.string.background_blur_amount), anchor = stringResource(Res.string.background_image)),
        SettingsFeature(stringResource(Res.string.background_dim), anchor = stringResource(Res.string.background_image)),
    )
    IosSec.Playback -> listOf(
        SettingsFeature(stringResource(Res.string.stream_quality), "SQ HQ UQ"),
        SettingsFeature(stringResource(Res.string.download_quality), stringResource(Res.string.download_quality_hint) + " SQ HQ UQ"),
        SettingsFeature(stringResource(Res.string.upgrade_quality), stringResource(Res.string.upgrade_quality_hint), anchor = stringResource(Res.string.download_quality)),
        SettingsFeature(stringResource(Res.string.stream_tags), stringResource(Res.string.stream_tags_hint)),
        SettingsFeature(stringResource(Res.string.haptics), stringResource(Res.string.haptics_hint)),
        SettingsFeature(stringResource(Res.string.anon_fallback), stringResource(Res.string.anon_fallback_hint)),
    )
    IosSec.Storage -> listOf(
        SettingsFeature(stringResource(Res.string.cache_limit), "cache кэш кеш"),
        SettingsFeature(stringResource(Res.string.cache_keep), "cache кэш кеш"),
        SettingsFeature(stringResource(Res.string.normalize_volume)),
        SettingsFeature(stringResource(Res.string.skip_edge_silence)),
        SettingsFeature(stringResource(Res.string.crossfade), stringResource(Res.string.crossfade_hint) + " crossfade кроссфейд кроссфейд фейд"),
        SettingsFeature(stringResource(Res.string.fade_curve), "crossfade кроссфейд fade", anchor = if (Prefs.crossfade) stringResource(Res.string.fade_curve) else stringResource(Res.string.crossfade)),
        SettingsFeature(stringResource(Res.string.crossfade_length), "crossfade кроссфейд fade", anchor = if (Prefs.crossfade) stringResource(Res.string.fade_curve) else stringResource(Res.string.crossfade)),
        SettingsFeature(stringResource(Res.string.offline_mode)),
        SettingsFeature(stringResource(Res.string.offline_auto), stringResource(Res.string.offline_auto_hint)),
        SettingsFeature(stringResource(Res.string.auto_cache_likes), stringResource(Res.string.auto_cache_likes_hint)),
        SettingsFeature(stringResource(Res.string.prefetch_wifi_only), stringResource(Res.string.prefetch_wifi_only_hint)),
        SettingsFeature(stringResource(Res.string.storage_cache_clear)),
        SettingsFeature(stringResource(Res.string.download_song_covers)),
        SettingsFeature(stringResource(Res.string.integrity_check)),
        SettingsFeature(stringResource(Res.string.clear_downloads)),
    )
    IosSec.Equalizer -> listOf(
        SettingsFeature(stringResource(Res.string.eq_preamp), "preamp предусилитель"),
        SettingsFeature(stringResource(Res.string.eq_preset_title)),
        SettingsFeature(stringResource(Res.string.eq_track_save), anchor = stringResource(Res.string.eq_preamp)),
        SettingsFeature(stringResource(Res.string.eq_import), stringResource(Res.string.eq_import_hint), anchor = stringResource(Res.string.eq_preset_title)),
        SettingsFeature(stringResource(Res.string.eq_export), anchor = stringResource(Res.string.eq_preset_title)),
        SettingsFeature(stringResource(Res.string.speed_label), "speed темп"),
        SettingsFeature(stringResource(Res.string.pitch_label), "pitch питч тон высота"),
        SettingsFeature(stringResource(Res.string.pitch_follow), stringResource(Res.string.pitch_follow_hint) + " pitch тон пластинка"),
    )
    IosSec.Network -> listOf(
        SettingsFeature(stringResource(Res.string.api_server), stringResource(Res.string.api_server_hint)),
        SettingsFeature(stringResource(Res.string.storage_first), stringResource(Res.string.storage_first_hint)),
        SettingsFeature(stringResource(Res.string.relay_auto)),
        SettingsFeature(stringResource(Res.string.relay_measure)),
    )
    IosSec.Auto -> listOf(
        SettingsFeature(stringResource(Res.string.car_autoplay), stringResource(Res.string.car_autoplay_hint) + " Bluetooth Auto"),
        SettingsFeature(stringResource(Res.string.car_scenario_add)),
    )
    IosSec.About -> listOf(
        SettingsFeature(stringResource(Res.string.ios_metrics)),
        SettingsFeature(stringResource(Res.string.ios_check_update)),
        SettingsFeature(stringResource(Res.string.support_app_ios)),
        SettingsFeature(stringResource(Res.string.support_discord)),
    )
    IosSec.Logs -> listOf(
        SettingsFeature(stringResource(Res.string.logs_copy)),
    )
    else -> emptyList()
}
