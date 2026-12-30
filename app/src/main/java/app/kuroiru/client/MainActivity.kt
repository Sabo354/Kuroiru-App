package app.kuroiru.client

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.kuroiru.client.data.Kind
import app.kuroiru.client.data.KuroiruApi
import app.kuroiru.client.data.Library
import app.kuroiru.client.data.Sync
import app.kuroiru.client.ui.CalendarScreen
import app.kuroiru.client.ui.DetailScreen
import app.kuroiru.client.ui.ExploreScreen
import app.kuroiru.client.ui.HomeScreen
import app.kuroiru.client.ui.Ink
import app.kuroiru.client.ui.KuroiruTheme
import app.kuroiru.client.ui.ListScreen
import app.kuroiru.client.ui.LocalApi
import app.kuroiru.client.ui.LocalLibrary
import app.kuroiru.client.ui.LocalOpen
import app.kuroiru.client.ui.LocalSync
import app.kuroiru.client.ui.SeasonScreen
import app.kuroiru.client.ui.SettingsScreen
import app.kuroiru.client.ui.SignInScreen
import app.kuroiru.client.ui.TagScreen

class MainActivity : ComponentActivity() {
    private var pending by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Ink.toArgb()), SystemBarStyle.dark(Ink.toArgb()))
        if (savedInstanceState == null) pending = routeFor(intent)
        val app = application as App
        app.startSync()
        setContent {
            KuroiruApp(app.api, app.library, app.sync, pending) { pending = null }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pending = routeFor(intent)
    }
}

/** https://kuroiru.co/anime/61987 or /manga/2, from a browser link or a notification. */
private fun routeFor(intent: Intent): String? {
    val parts = intent.data?.pathSegments ?: return null
    val id = parts.getOrNull(1)?.toIntOrNull() ?: return null
    return when (parts[0]) {
        "anime", "manga" -> "title/${parts[0]}/$id"
        else -> null
    }
}

private enum class Tab(val route: String, val label: Int, val icon: ImageVector) {
    HOME("home", R.string.nav_home, Icons.Default.Home),
    CALENDAR("calendar", R.string.nav_calendar, Icons.Default.DateRange),
    EXPLORE("explore", R.string.nav_explore, Icons.Default.Search),
    LIST("list", R.string.nav_list, Icons.AutoMirrored.Filled.List),
}

private fun NavHostController.goTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun KuroiruApp(api: KuroiruApi, library: Library, sync: Sync, link: String? = null, linkOpened: () -> Unit = {}) = KuroiruTheme {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    LaunchedEffect(link) {
        if (link != null) {
            nav.navigate(link)
            linkOpened()
        }
    }
    CompositionLocalProvider(
        LocalApi provides api,
        LocalLibrary provides library,
        LocalSync provides sync,
        LocalOpen provides { t -> nav.navigate("title/${t.kind.name.lowercase()}/${t.id}") },
    ) {
        Scaffold(
            bottomBar = {
                if (Tab.entries.any { it.route == route }) NavigationBar {
                    for (tab in Tab.entries) NavigationBarItem(
                        selected = route == tab.route,
                        onClick = { nav.goTab(tab.route) },
                        icon = { Icon(tab.icon, null) },
                        label = { Text(stringResource(tab.label), maxLines = 1) },
                    )
                }
            },
        ) { inset ->
            NavHost(nav, Tab.HOME.route, Modifier.padding(inset).consumeWindowInsets(inset)) {
                composable(Tab.HOME.route) { 
                    HomeScreen(
                        onSettings = { nav.navigate("settings") },
                        onSignIn = { nav.navigate("signin") },
                        onCalendar = { nav.goTab(Tab.CALENDAR.route) },
                        onExplore = { nav.goTab(Tab.EXPLORE.route) },
                        onSeason = { nav.navigate("season") },
                        onTag = { nav.navigate("tag/$it") },
                    )
                }
                composable(Tab.CALENDAR.route) { CalendarScreen() }
                composable(Tab.EXPLORE.route) { ExploreScreen(onSeason = { nav.navigate("season") }, onTag = { nav.navigate("tag/$it") }) }
                composable(Tab.LIST.route) { ListScreen(onSignIn = { nav.navigate("signin") }) }
                composable("settings") { SettingsScreen(nav::popBackStack, onSignIn = { nav.navigate("signin") }) }
                composable("signin") { SignInScreen(nav::popBackStack) }
                composable("season") { SeasonScreen(nav::popBackStack) }
                composable("tag/{tag}") { TagScreen(it.arguments?.getString("tag").orEmpty(), nav::popBackStack) }
                composable("title/{kind}/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
                    val kind = if (it.arguments?.getString("kind") == "manga") Kind.MANGA else Kind.ANIME
                    DetailScreen(kind, it.arguments!!.getInt("id"), nav::popBackStack, onTag = { t -> nav.navigate("tag/$t") })
                }
            }
        }
    }
}
