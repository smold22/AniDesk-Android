package ru.anidesk.app.ui.navigation

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import ru.anidesk.app.core.provider.AnimeProvider
import ru.anidesk.app.core.provider.YummyAnimeProvider
import ru.anidesk.app.core.provider.YummyAuthStore
import ru.anidesk.app.core.provider.YummySession
import ru.anidesk.app.core.network.SessionStore
import ru.anidesk.app.core.notifications.Notifications
import ru.anidesk.app.core.settings.SettingsStore
import ru.anidesk.app.ui.screens.AuthEntryScreen
import ru.anidesk.app.ui.screens.LoginScreen
import ru.anidesk.app.ui.screens.PlayerScreen
import ru.anidesk.app.ui.screens.ReleaseScreen
import ru.anidesk.app.ui.screens.SearchScreen
import ru.anidesk.app.ui.screens.YummyLoginScreen

object Routes {
    const val LOGIN = "login"
    const val ANIXART_LOGIN = "anixart_login"
    const val YUMMY_LOGIN = "yummy_login"
    const val MAIN = "main"
    const val SEARCH = "search"
    const val RELEASE = "release/{releaseId}"
    const val PLAYER = "player/{releaseId}/{dubberId}/{sourceId}/{position}/{sourceName}"

    fun release(releaseId: Int) = "release/$releaseId"

    fun player(
        releaseId: Int,
        dubberId: Int,
        sourceId: Int,
        position: Int,
        sourceName: String,
    ) = "player/$releaseId/$dubberId/$sourceId/$position/${Uri.encode(sourceName)}"
}

@Composable
fun AniDeskApp(
    api: AnimeProvider,
    yummyProvider: YummyAnimeProvider,
    sessionStore: SessionStore,
    yummyAuthStore: YummyAuthStore,
    settingsStore: SettingsStore,
    notificationReleaseId: Int = 0,
    notificationEvent: Int = 0,
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var anixartToken by remember { mutableStateOf<String?>(null) }
    var yummySession by remember { mutableStateOf<YummySession?>(null) }
    var authSkipped by remember { mutableStateOf(false) }
    var anixartLoaded by remember { mutableStateOf(false) }
    var yummyLoaded by remember { mutableStateOf(false) }
    var authSkippedLoaded by remember { mutableStateOf(false) }

    val loaded = anixartLoaded && yummyLoaded && authSkippedLoaded
    val loggedIn = anixartToken != null || yummySession != null

    var permissionRequested by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(loggedIn) {
        if (!permissionRequested && loggedIn && Build.VERSION.SDK_INT >= 33) {
            permissionRequested = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Уведомление открывает релиз независимо от авторизации: карточка релиза
    // доступна и без входа. notificationEvent позволяет повторно открыть тот же релиз.
    LaunchedEffect(notificationEvent, notificationReleaseId, loaded) {
        if (!loaded || notificationReleaseId <= 0) {
            return@LaunchedEffect
        }
        val currentRoute = navController.currentDestination?.route
            ?: return@LaunchedEffect
        val alreadyOpen = currentRoute == Routes.RELEASE &&
            navController.currentBackStackEntry?.arguments?.getInt("releaseId") == notificationReleaseId
        if (alreadyOpen) return@LaunchedEffect
        navController.navigate(Routes.release(notificationReleaseId)) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(Unit) {
        sessionStore.token.collect {
            anixartToken = it
            anixartLoaded = true
        }
    }

    LaunchedEffect(Unit) {
        yummyAuthStore.session.collect {
            yummySession = it
            yummyLoaded = true
        }
    }

    LaunchedEffect(Unit) {
        sessionStore.authSkipped.collect {
            authSkipped = it
            authSkippedLoaded = true
        }
    }

    LaunchedEffect(anixartToken, anixartLoaded) {
        if (!anixartLoaded) return@LaunchedEffect
        api.token = anixartToken
        if (anixartToken != null) {
            Notifications.runImmediately(context)
            val route = navController.currentDestination?.route
            if (route == Routes.ANIXART_LOGIN || route == Routes.YUMMY_LOGIN) {
                navController.navigate(Routes.MAIN) {
                    popUpTo(Routes.LOGIN) { inclusive = true }
                }
            }
        }
    }

    LaunchedEffect(yummySession, yummyLoaded) {
        if (!yummyLoaded) return@LaunchedEffect
        if (yummySession != null) {
            Notifications.runImmediately(context)
            val route = navController.currentDestination?.route
            if (route == Routes.ANIXART_LOGIN || route == Routes.YUMMY_LOGIN) {
                navController.navigate(Routes.MAIN) {
                    popUpTo(Routes.LOGIN) { inclusive = true }
                }
            }
        }
    }

    LaunchedEffect(loggedIn, loaded, authSkipped) {
        if (!loaded) return@LaunchedEffect
        val route = navController.currentDestination?.route ?: return@LaunchedEffect
        if (!loggedIn && !authSkipped && route == Routes.MAIN) {
            navController.navigate(Routes.LOGIN) {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    if (!loaded) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        return
    }

    NavHost(
        navController = navController,
        startDestination = if (loggedIn) Routes.MAIN else Routes.LOGIN,
    ) {
        composable(Routes.LOGIN) {
            AuthEntryScreen(
                anixartLoggedIn = anixartToken != null,
                yummyLoggedIn = yummySession != null,
                onAnixart = { navController.navigate(Routes.ANIXART_LOGIN) { launchSingleTop = true } },
                onYummy = { navController.navigate(Routes.YUMMY_LOGIN) { launchSingleTop = true } },
                onSkip = {
                    scope.launch {
                        sessionStore.setAuthSkipped(true)
                        navController.navigate(Routes.MAIN) {
                            popUpTo(Routes.LOGIN) { inclusive = true }
                        }
                    }
                },
                onContinue = {
                    navController.navigate(Routes.MAIN) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.ANIXART_LOGIN) {
            LoginScreen(api = api, sessionStore = sessionStore)
        }

        composable(Routes.YUMMY_LOGIN) {
            YummyLoginScreen(
                yummyProvider = yummyProvider,
                yummyAuthStore = yummyAuthStore,
                onBack = { navController.popBackStack() },
                onLoggedIn = {},
            )
        }

        composable(Routes.MAIN) {
            MainShell(
                api = api,
                yummyProvider = yummyProvider,
                sessionStore = sessionStore,
                yummyAuthStore = yummyAuthStore,
                settingsStore = settingsStore,
                token = anixartToken,
                authSkipped = authSkipped,
                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                onOpenRelease = { id -> navController.navigate(Routes.release(id)) },
            )
        }

        composable(Routes.SEARCH) {
            SearchScreen(
                api = api,
                settingsStore = settingsStore,
                onBack = { navController.popBackStack() },
                onOpenRelease = { id -> navController.navigate(Routes.release(id)) },
            )
        }

        composable(
            route = Routes.RELEASE,
            arguments = listOf(navArgument("releaseId") { type = NavType.IntType }),
        ) { backStackEntry ->
            val releaseId = backStackEntry.arguments?.getInt("releaseId") ?: 0
            ReleaseScreen(
                api = api,
                sessionStore = sessionStore,
                settingsStore = settingsStore,
                releaseId = releaseId,
                onBack = { navController.popBackStack() },
                onOpenRelease = { id -> navController.navigate(Routes.release(id)) },
                onPlay = { id, dubber, source, position, sourceName ->
                    navController.navigate(Routes.player(id, dubber, source, position, sourceName))
                },
            )
        }

        composable(
            route = Routes.PLAYER,
            arguments = listOf(
                navArgument("releaseId") { type = NavType.IntType },
                navArgument("dubberId") { type = NavType.IntType },
                navArgument("sourceId") { type = NavType.IntType },
                navArgument("position") { type = NavType.IntType },
                navArgument("sourceName") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val args = backStackEntry.arguments
            PlayerScreen(
                api = api,
                releaseId = args?.getInt("releaseId") ?: 0,
                dubberId = args?.getInt("dubberId") ?: 0,
                sourceId = args?.getInt("sourceId") ?: 0,
                startPosition = args?.getInt("position") ?: 0,
                sourceName = args?.getString("sourceName") ?: "Kodik",
                settingsStore = settingsStore,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
