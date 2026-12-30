package io.github.annusshahzad.solarx

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.annusshahzad.solarx.ui.login.LoginRoute
import io.github.annusshahzad.solarx.ui.monitor.HomeRoute
import io.github.annusshahzad.solarx.ui.theme.SolarXTheme
import io.github.annusshahzad.solarx.update.AppUpdateState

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
            val updateState by app.appUpdater.state.collectAsStateWithLifecycle()
            SolarXTheme(themeMode = themeMode) {
                SolarXNavHost()
                val ready = updateState as? AppUpdateState.Ready
                if (ready != null) {
                    AlertDialog(
                        onDismissRequest = { app.appUpdater.dismiss() },
                        title = { Text(stringResource(R.string.update_available_title)) },
                        text = { Text(stringResource(R.string.update_available_body, ready.versionName)) },
                        confirmButton = {
                            TextButton(onClick = { installUpdate(app) }) {
                                Text(stringResource(R.string.update_install))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { app.appUpdater.dismiss() }) {
                                Text(stringResource(R.string.update_later))
                            }
                        },
                    )
                }
            }
        }
    }

    private fun installUpdate(app: SolarXApplication) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName"),
                ),
            )
            return
        }
        app.appUpdater.installReadyUpdate()
        app.appUpdater.dismiss()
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
