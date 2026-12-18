package io.github.annusshahzad.solarx

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.annusshahzad.solarx.ui.login.LoginRoute
import io.github.annusshahzad.solarx.ui.monitor.HomeRoute
import io.github.annusshahzad.solarx.ui.theme.SolarXTheme

/** Matches windowSplashScreenAnimationDuration in themes.xml. */
private const val SPLASH_ANIMATION_MS = 900L
private const val SPLASH_EXIT_MS = 300L

private object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            val shownAt = SystemClock.uptimeMillis()
            splash.setKeepOnScreenCondition { SystemClock.uptimeMillis() - shownAt < SPLASH_ANIMATION_MS }
            splash.setOnExitAnimationListener { provider ->
                provider.iconView.animate().scaleX(1.6f).scaleY(1.6f).setDuration(SPLASH_EXIT_MS).start()
                provider.view.animate()
                    .alpha(0f)
                    .setDuration(SPLASH_EXIT_MS)
                    .withEndAction { provider.remove() }
                    .start()
            }
        }
        enableEdgeToEdge()
        setContent {
            val app = LocalContext.current.applicationContext as SolarXApplication
            val themeMode by app.settings.themeModeFlow.collectAsStateWithLifecycle()
            SolarXTheme(themeMode = themeMode) {
                SolarXNavHost()
            }
        }
    }
}

@Composable
private fun SolarXNavHost() {
    val navController = rememberNavController()
    val app = LocalContext.current.applicationContext as SolarXApplication
    NavHost(navController = navController, startDestination = Routes.LOGIN) {
        composable(Routes.LOGIN) {
            LoginRoute(onLoggedIn = {
                navController.navigate(Routes.HOME) {
                    popUpTo(Routes.LOGIN) { inclusive = true }
                    launchSingleTop = true
                }
            })
        }
        composable(Routes.HOME) {
            HomeRoute(onChangeInverter = {
                app.activeSession = null
                navController.navigate(Routes.LOGIN) {
                    popUpTo(Routes.HOME) { inclusive = true }
                    launchSingleTop = true
                }
            })
        }
    }
}
