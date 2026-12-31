package ru.anidesk.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import ru.anidesk.app.core.provider.AnimeProvider
import ru.anidesk.app.core.provider.FallbackAnimeProvider
import ru.anidesk.app.core.provider.YummyAuthStore
import ru.anidesk.app.core.network.Release
import ru.anidesk.app.core.network.SessionStore
import ru.anidesk.app.core.settings.SettingsStore
import ru.anidesk.app.ui.components.ErrorBox
import ru.anidesk.app.ui.components.HeaderIconButton
import ru.anidesk.app.ui.components.LoadingIndicator
import ru.anidesk.app.ui.components.ReleaseCard
import ru.anidesk.app.ui.components.TabHeader
import ru.anidesk.app.ui.seasonal.seasonalAvatarDecor
import ru.anidesk.app.ui.theme.AltBackground
import ru.anidesk.app.ui.theme.Carmine
import ru.anidesk.app.ui.theme.MainText
import ru.anidesk.app.ui.theme.ThirdText

@Composable
fun ProfileScreen(
    api: AnimeProvider,
    sessionStore: SessionStore,
    yummyAuthStore: YummyAuthStore,
    settingsStore: SettingsStore,
    onOpenRelease: (Int) -> Unit,
    onBack: () -> Unit,
    onOpenAnixartLogin: () -> Unit,
    onOpenYummyLogin: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val fallback = api as? FallbackAnimeProvider
    val anixart = fallback?.anixart ?: api

    val anixartToken by sessionStore.token.collectAsStateWithLifecycle(initialValue = null)
    val anixartId by sessionStore.profileId.collectAsStateWithLifecycle(initialValue = null)
    val yummySession by yummyAuthStore.session.collectAsStateWithLifecycle()
    val activeAccountSetting by settingsStore.activeAccount.collectAsStateWithLifecycle(initialValue = 0)

    var anixartLogin by remember { mutableStateOf("") }
    var anixartAvatar by remember { mutableStateOf("") }
    var history by remember { mutableStateOf<List<Release>>(emptyList()) }
    var favorites by remember { mutableStateOf<List<Release>>(emptyList()) }
    var listsLoading by remember { mutableStateOf(false) }
    var listsError by remember { mutableStateOf<String?>(null) }

    val loggedAnixart = anixartToken != null && anixartId != null
    val loggedYummy = yummySession != null
    val effectiveAccount = when {
        activeAccountSetting == 1 && loggedYummy -> 1
        activeAccountSetting == 0 && loggedAnixart -> 0
        loggedAnixart -> 0
        loggedYummy -> 1
        else -> activeAccountSetting
    }

    LaunchedEffect(loggedAnixart, anixartId) {
        val id = anixartId
        if (loggedAnixart && id != null) {
            runCatching { anixart.profile(id) }
                .onSuccess { response ->
                    anixartLogin = response.profile?.login ?: ""
                    anixartAvatar = response.profile?.avatar ?: ""
                }
        } else {
            anixartLogin = ""
            anixartAvatar = ""
        }
    }

    LaunchedEffect(loggedAnixart, loggedYummy, effectiveAccount) {
        if (!loggedAnixart && !loggedYummy) {
            history = emptyList()
            favorites = emptyList()
            listsError = null
            return@LaunchedEffect
        }
        listsLoading = true
        listsError = null
        try {
            history = runCatching { api.history(0).content }.getOrDefault(emptyList())
            favorites = runCatching { api.favorites(0).content }.getOrDefault(emptyList())
        } finally {
            listsLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TabHeader(
            "Профиль",
            onBack,
            trailing = {
                HeaderIconButton(
                    icon = Icons.Filled.Settings,
                    contentDescription = "Настройки",
                    onClick = onOpenSettings,
                )
            },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant, thickness = 1.dp)
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            if (!loggedAnixart || !loggedYummy) {
                item {
                    if (!loggedAnixart && !loggedYummy) {
                        GuestLoginState(
                            onOpenAnixart = onOpenAnixartLogin,
                            onOpenYummy = onOpenYummyLogin,
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            if (!loggedAnixart) {
                                Button(
                                    onClick = onOpenAnixartLogin,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AltBackground, contentColor = MainText),
                                ) {
                                    Text("Войти в Anixart", fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                            if (!loggedYummy) {
                                Button(
                                    onClick = onOpenYummyLogin,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = AltBackground, contentColor = MainText),
                                ) {
                                    Text("Войти в YummyAnime", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            if (loggedAnixart) {
                item {
                    AccountCard(
                        service = "Anixart",
                        login = anixartLogin.ifEmpty { "Аккаунт Anixart" },
                        profileId = anixartId ?: 0,
                        avatar = anixartAvatar,
                        onLogout = {
                            scope.launch {
                                settingsStore.setServerNotificationPrefsVersion(0)
                                settingsStore.setNotificationsInitialized(false)
                                settingsStore.setNotifiedNotificationIds(emptySet())
                                settingsStore.setEpisodeBaseline(emptyMap())
                                settingsStore.setEpisodeBaselineInitialized(false)
                                sessionStore.clear()
                            }
                        },
                    )
                }
            }

            if (loggedYummy) {
                item {
                    val session = yummySession
                    if (session != null) {
                        AccountCard(
                            service = "YummyAnime",
                            login = session.login.ifEmpty { "Аккаунт YummyAnime" },
                            profileId = session.profileId,
                            avatar = session.avatar,
                            onLogout = {
                                scope.launch { yummyAuthStore.clear() }
                            },
                        )
                    }
                }
            }

            if (loggedAnixart && loggedYummy) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "История и избранное",
                            fontSize = 13.sp,
                            color = ThirdText,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AccountSwitchButton(
                                title = "Anixart",
                                selected = effectiveAccount == 0,
                                onClick = { scope.launch { settingsStore.setActiveAccount(0) } },
                            )
                            AccountSwitchButton(
                                title = "YummyAnime",
                                selected = effectiveAccount == 1,
                                onClick = { scope.launch { settingsStore.setActiveAccount(1) } },
                            )
                        }
                    }
                }
            }

            if (listsLoading) {
                item { LoadingIndicator() }
            } else if (listsError != null) {
                item { ErrorBox(listsError!!) }
            } else if (loggedAnixart || loggedYummy) {
                if (history.isNotEmpty()) {
                    item { SectionLabel("Продолжить просмотр") }
                    item {
                        PreviewRow(
                            releases = history,
                            onOpenRelease = onOpenRelease,
                            onOpenAll = onOpenHistory,
                        )
                    }
                }

                if (favorites.isNotEmpty()) {
                    item { SectionLabel("Избранное") }
                    item {
                        PreviewRow(
                            releases = favorites,
                            onOpenRelease = onOpenRelease,
                            onOpenAll = onOpenFavorites,
                        )
                    }
                }

                if (history.isEmpty() && favorites.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            Text("Пока пусто", color = ThirdText, fontSize = 14.sp)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun AccountCard(
    service: String,
    login: String,
    profileId: Int,
    avatar: String,
    onLogout: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = service,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Carmine,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = avatar.ifEmpty { null },
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .seasonalAvatarDecor()
                    .clip(RoundedCornerShape(8.dp))
                    .background(AltBackground),
                contentScale = ContentScale.Crop,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = login,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MainText,
                )
                Text(
                    text = "ID: $profileId",
                    fontSize = 13.sp,
                    color = ThirdText,
                )
            }
            Button(
                onClick = onLogout,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AltBackground,
                    contentColor = Carmine,
                ),
            ) {
                Text("Выйти", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AccountSwitchButton(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Carmine else AltBackground,
            contentColor = if (selected) androidx.compose.ui.graphics.Color.White else MainText,
        ),
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun GuestLoginState(
    onOpenAnixart: () -> Unit,
    onOpenYummy: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Вы не вошли в аккаунт",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = MainText,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Войдите в Anixart или YummyAnime, чтобы синхронизировать историю и закладки",
            fontSize = 13.sp,
            color = ThirdText,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onOpenAnixart,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Carmine),
        ) {
            Text("Войти в Anixart", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onOpenYummy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AltBackground, contentColor = MainText),
        ) {
            Text("Войти в YummyAnime", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PreviewRow(
    releases: List<Release>,
    onOpenRelease: (Int) -> Unit,
    onOpenAll: () -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(releases.take(6), key = { index, item -> "${item.id}_$index" }) { _, release ->
            ReleaseCard(
                release = release,
                onClick = { onOpenRelease(release.id) },
                modifier = Modifier.width(110.dp),
            )
        }
        if (releases.size > 6) {
            item(key = "watch_all") {
                WatchAllCard(onClick = onOpenAll, modifier = Modifier.width(110.dp))
            }
        }
    }
}

@Composable
private fun WatchAllCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(6.dp))
            .background(AltBackground)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = ThirdText,
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = "Смотреть всё",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MainText,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

@Composable
private fun SectionLabel(title: String) {
    Text(
        text = title,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        color = MainText,
        modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 6.dp),
    )
}
