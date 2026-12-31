package com.TJPK.tapsiris

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.TJPK.tapsiris.data.local.OneCSettingsManager
import com.TJPK.tapsiris.data.local.UserManager
import com.TJPK.tapsiris.data.remote.Session
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.TJPK.tapsiris.data.repository.ScheduleRepositoryImpl
import com.TJPK.tapsiris.domain.model.WeekType
import com.TJPK.tapsiris.notifications.NotificationHelper
import com.TJPK.tapsiris.presentation.auth.AuthScreen
import com.TJPK.tapsiris.presentation.notifications.NotificationsScreen
import com.TJPK.tapsiris.presentation.schedule.ScheduleScreen
import com.TJPK.tapsiris.presentation.schedule.ScheduleScreenContent
import com.TJPK.tapsiris.presentation.schedule.ScheduleUiEvent
import com.TJPK.tapsiris.presentation.schedule.ScheduleUiState
import com.TJPK.tapsiris.presentation.schedule.ScheduleViewModel
import com.TJPK.tapsiris.presentation.settings.SettingsScreen
import com.TJPK.tapsiris.ui.theme.TapsirizTheme
import com.TJPK.tapsiris.utils.LanguageManager
import com.TJPK.tapsiris.utils.ThemeManager
import com.TJPK.tapsiris.utils.ThemeMode

/**
 * Экраны навигации приложения.
 */
enum class AppScreen {
    AUTH,
    STUDY,
    SCHEDULE,
    SETTINGS,
    NOTIFICATIONS
}

/**
 * Главная активность приложения.
 * Инициализирует зависимости, тему, язык и навигацию между экранами.
 */
class MainActivity : AppCompatActivity() {

    private val viewModel: ScheduleViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val settingsManager = OneCSettingsManager(applicationContext)
                val userManager = UserManager(applicationContext)
                val repository = ScheduleRepositoryImpl(settingsManager, applicationContext)
                return ScheduleViewModel(
                    repository,
                    settingsManager,
                    userManager,
                    applicationContext
                ) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        LanguageManager.applySavedLanguage(this)
        ThemeManager.init(this)
        NotificationHelper.createNotificationChannels(this)

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        UserManager(this).apply { if (!isLoggedIn()) logout() }

        val syncEnabled = getSharedPreferences("tapsiris_sync", MODE_PRIVATE)
            .getBoolean("enabled", true)
        com.TJPK.tapsiris.sync.SyncScheduler.configure(this, syncEnabled)

        setContent {
            val themeMode by ThemeManager.themeModeState.collectAsState()
            val themePalette by ThemeManager.themePaletteState.collectAsState()
            val isSystemDark = isSystemInDarkTheme()

            val isDark = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            TapsirizTheme(darkTheme = isDark, palette = themePalette) {
                val userManager = remember { UserManager(applicationContext) }
                val settingsManager = remember { OneCSettingsManager(applicationContext) }
                val repository = remember {
                    ScheduleRepositoryImpl(settingsManager, applicationContext)
                }

                var currentScreen by remember {
                    mutableStateOf(
                        if (userManager.isLoggedIn()) AppScreen.SCHEDULE else AppScreen.AUTH
                    )
                }

                var userProfile by remember {
                    mutableStateOf(userManager.getUserProfile())
                }

                val uiState by viewModel.uiState.collectAsState()

                BackHandler(
                    enabled = currentScreen == AppScreen.STUDY || currentScreen == AppScreen.SETTINGS ||
                            currentScreen == AppScreen.NOTIFICATIONS
                ) {
                    currentScreen = AppScreen.SCHEDULE
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Crossfade(
                        targetState = currentScreen,
                        label = "screen_transition"
                    ) { screen ->
                        when (screen) {
                            AppScreen.AUTH -> {
                                AuthScreen(
                                    onAuthenticate = repository::authenticate,
                                    onAuthSuccess = { profile ->
                                        userManager.saveUser(profile)
                                        userProfile = profile
                                        viewModel.onEvent(
                                            ScheduleUiEvent.UpdateUserContext(profile)
                                        )
                                        currentScreen = AppScreen.SCHEDULE
                                    }
                                )
                            }

                            AppScreen.STUDY -> {
                                com.TJPK.tapsiris.presentation.StudyScreen(
                                    uiState.selectedGroup?.id.orEmpty(),
                                    com.TJPK.tapsiris.data.localSource?.study
                                        ?: com.TJPK.tapsiris.data.repository.StudyApi
                                ) { currentScreen = AppScreen.SCHEDULE }
                            }

                            AppScreen.SCHEDULE -> {
                                ScheduleScreen(
                                    viewModel = viewModel,
                                    onStudy = { currentScreen = AppScreen.STUDY },
                                    onOpenSettings = {
                                        currentScreen = AppScreen.SETTINGS
                                    },
                                    onOpenNotifications = {
                                        currentScreen = AppScreen.NOTIFICATIONS
                                    }
                                )
                            }

                            AppScreen.SETTINGS -> {
                                SettingsScreen(
                                    userProfile = userProfile,
                                    serverConfig = uiState.serverConfig,
                                    onNavigateBack = {
                                        currentScreen = AppScreen.SCHEDULE
                                    },
                                    onLogout = {
                                        Session.logout(this@MainActivity, lifecycleScope)
                                        userManager.logout()
                                        val profile = userManager.getUserProfile()
                                        userProfile = profile
                                        viewModel.onEvent(
                                            ScheduleUiEvent.UpdateUserContext(profile)
                                        )
                                        currentScreen = AppScreen.AUTH
                                    }
                                )
                            }

                            AppScreen.NOTIFICATIONS -> {
                                NotificationsScreen(
                                    onNavigateBack = {
                                        currentScreen = AppScreen.SCHEDULE
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
