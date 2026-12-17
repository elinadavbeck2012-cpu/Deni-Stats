package il.deni.tracker

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import il.deni.tracker.ui.*

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_GAME_ID = "gameId"
        const val EXTRA_NEWS_ID = "newsId"
        const val EXTRA_GAMEDAY_ID = "gamedayId"
        const val EXTRA_ROUTE = "route"
        fun routeOf(i: Intent?): String? = i?.getStringExtra(EXTRA_ROUTE) ?: i?.getStringExtra(EXTRA_GAMEDAY_ID)?.let { "gameday/$it" } ?: i?.getStringExtra(EXTRA_NEWS_ID)?.let { "news/$it" } ?: i?.getStringExtra(EXTRA_GAME_ID)?.let { "game/$it" }
    }

    private val vm: MainViewModel by viewModels()
    private val pendingGame = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingGame.value = routeOf(intent)
        setContent {
            DeniTheme {
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    vm.refreshAll()
                    vm.applyNewsSchedule()
                    vm.checkUpdate(manual = false)
                }
                AppRoot(vm, pendingGame)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingGame.value = routeOf(intent)
        vm.refreshAll()
    }

    override fun onStart() {
        super.onStart()
        // coming back to the app (possibly mid-game): refresh schedule, which also re-arms tracking
        if (vm.identity.value != null) vm.refreshAll()
        vm.checkNews(manual = false) // Shams reports: checked automatically on every entry
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable
private fun AppRoot(vm: MainViewModel, pendingGame: MutableState<String?>) {
    val nav = rememberNavController()
    val tabs = listOf(
        Tab("home", "בית", Icons.Filled.Home),
        Tab("schedule", "משחקים", Icons.Filled.CalendarMonth),
        Tab("averages", "ממוצעים", Icons.Filled.BarChart),
        Tab("standings", "טבלה", Icons.Filled.EmojiEvents),
        Tab("settings", "הגדרות", Icons.Filled.Settings),
    )
    LaunchedEffect(pendingGame.value) {
        pendingGame.value?.let { nav.navigate(it) { launchSingleTop = true }; pendingGame.value = null }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    Scaffold(contentWindowInsets = WindowInsets.statusBars) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            NavHost(nav, startDestination = "home", modifier = Modifier.fillMaxSize()) {
                composable("home") { HomeScreen(vm, onOpenNews = { nav.navigate("news/$it") }, onOpenGameDay = { nav.navigate("gameday/$it") }, onOpenUpdates = { nav.navigate("settings/updates") }) { nav.navigate("game/$it") } }
                composable("schedule") { ScheduleScreen(vm, onOpenGameDay = { nav.navigate("gameday/$it") }) { nav.navigate("game/$it") } }
                composable("averages") { AveragesScreen(vm) }
                composable("standings") { StandingsScreen(vm) }
                composable("settings") { SettingsScreen(vm) { nav.navigate(it) } }
                composable("settings/message") { MessageSettingsScreen(vm) { nav.popBackStack() } }
                composable("settings/news") { NewsSettingsScreen(vm) { nav.popBackStack() } }
                composable("settings/gameday") { GameDaySettingsScreen(vm, { nav.popBackStack() }) { nav.navigate("settings/image") } }
                composable("gameday/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    GameDayScreen(vm, e.arguments!!.getString("id")!!, onEdit = { nav.navigate("settings/gameday") }) { nav.popBackStack() }
                }
                composable("settings/notifications") { NotificationTestScreen(vm) { nav.popBackStack() } }
                composable("settings/trade") { TradeSettingsScreen(vm, { nav.popBackStack() }) { nav.navigate("settings/image") } }
                composable("settings/names") { PlayerNamesScreen(vm) { nav.popBackStack() } }
                composable("settings/allstar") { AllStarSettingsScreen(vm) { nav.popBackStack() } }
                composable("settings/alarm") { AlarmSettingsScreen(vm) { nav.popBackStack() } }
                composable("settings/updates") { UpdatesScreen(vm) { nav.popBackStack() } }
                composable("settings/image") { ImageSettingsScreen(vm) { nav.popBackStack() } }
                composable("news/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    NewsDetailScreen(vm, e.arguments!!.getString("id")!!) { nav.popBackStack() }
                }
                composable("game/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                    GameScreen(vm, e.arguments!!.getString("id")!!, onGameDay = { nav.navigate("gameday/$it") }) { nav.popBackStack() }
                }
            }
            FloatingNavBar(
                tabs.map { Triple(it.route, it.label, it.icon) }, current,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            ) { route ->
                // Tapping a tab always goes to that tab's MAIN screen: nested screens are closed and nothing is
                // restored (the schedule reopens at the current month); tapping the tab you are already on
                // scrolls it back to the top / current month.
                if (current == route) vm.tabReselected(route)
                else nav.navigate(route) {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = false }
                    launchSingleTop = true; restoreState = false
                }
            }
        }
    }
}

/** Floating, rounded, elevated bottom bar that hovers above the content. */
@Composable
private fun FloatingNavBar(tabs: List<Triple<String, String, ImageVector>>, current: String?, modifier: Modifier, onClick: (String) -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(32.dp), tonalElevation = 8.dp, shadowElevation = 16.dp, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { (route, label, icon) ->
                val selected = current == route || (route == "settings" && current?.startsWith("settings/") == true)
                val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, label = "tabbg")
                val fg by animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, label = "tabfg")
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(bg).clickable { onClick(route) }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, contentDescription = label, tint = fg)
                    AnimatedVisibility(selected) { Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                }
            }
        }
    }
}
