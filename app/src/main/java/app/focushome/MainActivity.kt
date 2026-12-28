package app.focushome

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.focushome.ui.DigestScreen
import app.focushome.ui.DrawerScreen
import app.focushome.ui.FocusTheme
import app.focushome.ui.HomeScreen
import app.focushome.ui.InsightsScreen
import app.focushome.ui.SetupScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_ROUTE = "route"
    }

    private val vm: MainViewModel by viewModels()

    /** Route asked for by an intent, with a stamp so the same route twice still triggers. */
    private val routeRequests = MutableStateFlow<Pair<String, Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        routeRequests.value = routeOf(intent) to System.nanoTime()
        setContent {
            FocusTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppNav(vm, routeRequests)
                }
            }
        }
    }

    // Pressing the home button while already in the launcher arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        routeRequests.value = routeOf(intent) to System.nanoTime()
    }

    override fun onResume() {
        super.onResume()
        vm.refresh()
    }

    private fun routeOf(intent: Intent?): String = intent?.getStringExtra(EXTRA_ROUTE) ?: "home"
}

@Composable
private fun AppNav(vm: MainViewModel, routeRequests: StateFlow<Pair<String, Long>?>) {
    val nav = rememberNavController()
    val request by routeRequests.collectAsState()

    NavHost(navController = nav, startDestination = "home") {
        composable("home") { HomeScreen(vm, onOpen = { nav.navigate(it) { launchSingleTop = true } }) }
        composable("drawer") { DrawerScreen(vm) }
        composable("insights") { InsightsScreen(vm) }
        composable("digest") { DigestScreen(vm) }
        composable("setup") { SetupScreen(vm) }
    }

    LaunchedEffect(request) {
        val route = request?.first ?: return@LaunchedEffect
        if (route == "home") {
            nav.popBackStack("home", inclusive = false)
        } else {
            nav.navigate(route) { launchSingleTop = true }
        }
    }
}
