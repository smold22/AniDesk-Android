package ru.anidesk.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.anidesk.app.core.provider.AnimeProvider
import ru.anidesk.app.core.provider.YummyAnimeProvider
import ru.anidesk.app.core.provider.YummyAuthStore
import ru.anidesk.app.core.network.SessionStore
import ru.anidesk.app.core.settings.SettingsStore
import ru.anidesk.app.ui.screens.AuthEntryScreen
import ru.anidesk.app.ui.screens.LoginScreen
import ru.anidesk.app.ui.screens.YummyLoginScreen
import ru.anidesk.app.ui.screens.BookmarksScreen
import ru.anidesk.app.ui.screens.CollectionsScreen
import ru.anidesk.app.ui.screens.DiscoverScreen
import ru.anidesk.app.ui.screens.DonateScreen
import ru.anidesk.app.ui.screens.FavoritesScreen
import ru.anidesk.app.ui.screens.HistoryScreen
import ru.anidesk.app.ui.screens.HomeScreen
import ru.anidesk.app.ui.screens.NotificationsScreen
import ru.anidesk.app.ui.screens.ProfileScreen
import ru.anidesk.app.ui.screens.SettingsScreen
import ru.anidesk.app.ui.seasonal.LocalSeasonalDecorationsEnabled
import ru.anidesk.app.ui.seasonal.SeasonalBarDecoration
import ru.anidesk.app.ui.seasonal.SeasonalOverlay
import ru.anidesk.app.ui.seasonal.SeasonalTheme
import ru.anidesk.app.ui.seasonal.rememberSeasonalTheme
import ru.anidesk.app.ui.theme.Carmine
import ru.anidesk.app.ui.theme.MainText
import ru.anidesk.app.ui.theme.NavBarBackground
import ru.anidesk.app.ui.theme.ThirdText

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("home", "Главная", Icons.Filled.Home),
    Tab("discover", "Смотрят", Icons.Filled.Explore),
    Tab("bookmarks", "Закладки", Icons.Filled.Bookmarks),
    Tab("collections", "Подборки", Icons.Filled.Collections),
    Tab("profile", "Профиль", Icons.Filled.Person),
)

@Composable
fun MainShell(
    api: AnimeProvider,
    yummyProvider: YummyAnimeProvider,
    sessionStore: SessionStore,
    yummyAuthStore: YummyAuthStore,
    settingsStore: SettingsStore,
    token: String?,
    authSkipped: Boolean,
    onOpenSearch: () -> Unit,
    onOpenRelease: (Int) -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val seasonalDecorations by settingsStore.seasonalDecorationsEnabled
        .collectAsStateWithLifecycle(initialValue = true)
    val seasonalTheme = rememberSeasonalTheme()

    CompositionLocalProvider(LocalSeasonalDecorationsEnabled provides seasonalDecorations) {
    androidx.compose.material3.Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
            ) {
                SeasonalBarDecoration()
            }
        },
        bottomBar = {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalRippleConfiguration provides null,
            ) {
                NavigationBar(
                    containerColor = NavBarBackground,
                    tonalElevation = 0.dp,
                ) {
                    TABS.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            when {
                                                !selected -> Color.Transparent
                                                seasonalTheme == SeasonalTheme.HALLOWEEN -> Color(0x66FF7A1A)
                                                else -> Carmine.copy(alpha = 0.15f)
                                            }
                                        )
                                        .padding(horizontal = 16.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) Carmine else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            },
                            label = {
                                Text(
                                    tab.label,
                                    color = if (selected) Carmine else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Carmine,
                                selectedTextColor = Carmine,
                                indicatorColor = Color.Transparent,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            MainNavHost(
                navController = navController,
                modifier = Modifier.fillMaxSize(),
                startDestination = "home",
                api = api,
                yummyProvider = yummyProvider,
                sessionStore = sessionStore,
                yummyAuthStore = yummyAuthStore,
                token = token,
                settingsStore = settingsStore,
                onOpenSearch = onOpenSearch,
                onOpenRelease = onOpenRelease,
            )
            SeasonalOverlay()
        }
    }
    }
}

@Composable
private fun MainNavHost(
    navController: androidx.navigation.NavHostController,
    modifier: Modifier = Modifier,
    startDestination: String,
    api: AnimeProvider,
    yummyProvider: YummyAnimeProvider,
    sessionStore: SessionStore,
    yummyAuthStore: YummyAuthStore,
    token: String?,
    settingsStore: SettingsStore,
    onOpenSearch: () -> Unit,
    onOpenRelease: (Int) -> Unit,
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier,
    ) {
        composable("login") {
            val yummySession by yummyAuthStore.session.collectAsStateWithLifecycle()
            AuthEntryScreen(
                anixartLoggedIn = token != null,
                yummyLoggedIn = yummySession != null,
                onAnixart = { navController.navigate("anixart_login") { launchSingleTop = true } },
                onYummy = { navController.navigate("yummy_login") { launchSingleTop = true } },
                onSkip = {
                    navController.navigate("home") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onContinue = {
                    navController.navigate("profile") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        }
        composable("anixart_login") {
            LoginScreen(api = api, sessionStore = sessionStore)
        }
        composable("yummy_login") {
            YummyLoginScreen(
                yummyProvider = yummyProvider,
                yummyAuthStore = yummyAuthStore,
                onBack = { navController.popBackStack() },
                onLoggedIn = {
                    navController.navigate("profile") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        }
        composable("home") {
            HomeScreen(
                api = api,
                settingsStore = settingsStore,
                onOpenRelease = onOpenRelease,
                onOpenSearch = onOpenSearch,
                onOpenNotifications = {
                    navController.navigate("notifications") { launchSingleTop = true }
                },
            )
        }
        composable("notifications") {
            NotificationsScreen(
                api = api,
                onOpenRelease = onOpenRelease,
                onBack = { navController.popBackStack() },
            )
        }
        composable("discover") {
            DiscoverScreen(
                api = api,
                settingsStore = settingsStore,
                onOpenRelease = onOpenRelease,
                onBack = {
                    navController.navigate("home") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        }
        composable("bookmarks") {
            BookmarksScreen(
                api = api,
                settingsStore = settingsStore,
                onOpenRelease = onOpenRelease,
                onBack = {
                    navController.navigate("home") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        }
        composable("collections") {
            CollectionsScreen(
                api = api,
                sessionStore = sessionStore,
                settingsStore = settingsStore,
                onOpenRelease = onOpenRelease,
                onBack = {
                    navController.navigate("home") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        }
        composable("settings") {
            SettingsScreen(
                api = api,
                settingsStore = settingsStore,
                onBack = { navController.popBackStack() },
                onOpenDonate = { navController.navigate("donate") { launchSingleTop = true } },
            )
        }
        composable("donate") {
            DonateScreen(navController)
        }
        composable("profile") {
            ProfileScreen(
                api = api,
                sessionStore = sessionStore,
                yummyAuthStore = yummyAuthStore,
                settingsStore = settingsStore,
                onOpenRelease = onOpenRelease,
                onBack = {
                    navController.navigate("home") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onOpenAnixartLogin = {
                    navController.navigate("anixart_login") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onOpenYummyLogin = {
                    navController.navigate("yummy_login") {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onOpenHistory = {
                    navController.navigate("history") { launchSingleTop = true }
                },
                onOpenFavorites = {
                    navController.navigate("favorites") { launchSingleTop = true }
                },
                onOpenSettings = {
                    navController.navigate("settings") { launchSingleTop = true }
                },
            )
        }
        composable("history") {
            HistoryScreen(
                api = api,
                settingsStore = settingsStore,
                onOpenRelease = onOpenRelease,
                onBack = { navController.popBackStack() },
            )
        }
        composable("favorites") {
            FavoritesScreen(
                api = api,
                settingsStore = settingsStore,
                onOpenRelease = onOpenRelease,
                onBack = { navController.popBackStack() },
            )
        }
    }
}