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
import androidx.compose.foundation.layout.padding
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
    companion object { const val EXTRA_GAME_ID = "gameId" }

    private val vm: MainViewModel by viewModels()
    private val pendingGame = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingGame.value = intent?.getStringExtra(EXTRA_GAME_ID)
        setContent {
            DeniTheme {
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    vm.refreshAll()
                }
                AppRoot(vm, pendingGame)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingGame.value = intent.getStringExtra(EXTRA_GAME_ID)
        vm.refreshAll()
    }

    override fun onStart() {
        super.onStart()
        // coming back to the app (possibly mid-game): refresh schedule, which also re-arms tracking
        if (vm.identity.value != null) vm.refreshAll()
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
    )
    LaunchedEffect(pendingGame.value) {
        pendingGame.value?.let { nav.navigate("game/$it") { launchSingleTop = true }; pendingGame.value = null }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = current == t.route,
                        onClick = {
                            nav.navigate(t.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true; restoreState = true
                            }
                        },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { HomeScreen(vm) { nav.navigate("game/$it") } }
            composable("schedule") { ScheduleScreen(vm) { nav.navigate("game/$it") } }
            composable("averages") { AveragesScreen(vm) }
            composable("standings") { StandingsScreen(vm) }
            composable("game/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { e ->
                GameScreen(vm, e.arguments!!.getString("id")!!) { nav.popBackStack() }
            }
        }
    }
}
