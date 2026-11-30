package com.swara.ai.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SystemIntentsRepository
import com.swara.ai.presentation.chat.ChatScreen
import com.swara.ai.presentation.device.DeviceScreen
import com.swara.ai.presentation.history.HistoryScreen
import com.swara.ai.presentation.home.HomeScreen
import com.swara.ai.presentation.login.LoginScreen
import com.swara.ai.presentation.memory.MemoryScreen
import com.swara.ai.presentation.onboarding.OnboardingScreen
import com.swara.ai.presentation.productivity.NotesScreen
import com.swara.ai.presentation.productivity.RemindersScreen
import com.swara.ai.presentation.productivity.TasksScreen
import com.swara.ai.presentation.profile.ProfileScreen
import com.swara.ai.presentation.register.RegisterScreen
import com.swara.ai.presentation.settings.SettingsScreen
import com.swara.ai.presentation.settings.WakeWordSettingsScreen
import com.swara.ai.presentation.splash.SplashScreen
import com.swara.ai.presentation.voiceidentity.VoiceEnrollmentScreen
import com.swara.ai.presentation.voiceidentity.VoiceIdentitySettingsScreen
import com.swara.ai.presentation.voiceidentity.VoiceVerificationTestScreen

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Onboarding : Screen("onboarding")
    object Login : Screen("login")
    object Register : Screen("register")
    object Home : Screen("home")
    object Chat : Screen("chat")
    object Notes : Screen("notes")
    object Tasks : Screen("tasks")
    object Reminders : Screen("reminders")
    object Settings : Screen("settings")
    object WakeWordSettings : Screen("wake_word_settings")
    object Profile : Screen("profile")
    object History : Screen("history")
    object Memory : Screen("memory")
    object Devices : Screen("devices")
    object VoiceIdentitySettings : Screen("voice_identity_settings")
    object VoiceEnrollment : Screen("voice_enrollment")
    object VoiceVerificationTest : Screen("voice_verification_test")
}

@Composable
fun NavGraph(
    navController: NavHostController = rememberNavController(),
    billingRepository: BillingRepository,
    systemIntentsRepository: SystemIntentsRepository
) {
    fun resetToLogin() {
        navController.navigate(Screen.Login.route) {
            popUpTo(0) { inclusive = true }
        }
    }

    NavHost(
        navController = navController,
        startDestination = Screen.Splash.route
    ) {
        composable(route = Screen.Splash.route) {
            SplashScreen(
                onNavigateNext = { nextRoute ->
                    navController.navigate(nextRoute) {
                        popUpTo(Screen.Splash.route) { inclusive = true }
                    }
                }
            )
        }

        composable(route = Screen.Onboarding.route) {
            OnboardingScreen(
                onFinishOnboarding = {
                    navController.navigate(Screen.Register.route) {
                        popUpTo(Screen.Onboarding.route) { inclusive = true }
                    }
                }
            )
        }

        composable(route = Screen.Login.route) {
            LoginScreen(
                onNavigateHome = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                },
                onNavigateToRegister = {
                    navController.navigate(Screen.Register.route)
                }
            )
        }

        composable(route = Screen.Register.route) {
            RegisterScreen(
                onRegisterSuccess = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onNavigateToLogin = {
                    navController.navigate(Screen.Login.route) {
                        popUpTo(Screen.Register.route) { inclusive = true }
                    }
                }
            )
        }

        composable(route = Screen.Home.route) {
            HomeScreen(
                onNavigateToChat = { navController.navigate(Screen.Chat.route) },
                onNavigateToNotes = { navController.navigate(Screen.Notes.route) },
                onNavigateToTasks = { navController.navigate(Screen.Tasks.route) },
                onNavigateToReminders = { navController.navigate(Screen.Reminders.route) },
                onNavigateToHistory = { navController.navigate(Screen.History.route) },
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                onNavigateToProfile = { navController.navigate(Screen.Profile.route) },
                onNavigateToMemory = { navController.navigate(Screen.Memory.route) },
                onNavigateToDevices = { navController.navigate(Screen.Devices.route) }
            )
        }

        composable(route = Screen.Chat.route) {
            ChatScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Notes.route) {
            NotesScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Tasks.route) {
            TasksScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Reminders.route) {
            RemindersScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Settings.route) {
            SettingsScreen(
                billingRepository = billingRepository,
                systemIntentsRepository = systemIntentsRepository,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToVoiceIdentity = { navController.navigate(Screen.VoiceIdentitySettings.route) },
                onNavigateToWakeWord = { navController.navigate(Screen.WakeWordSettings.route) },
                onNavigateToDevices = { navController.navigate(Screen.Devices.route) },
                onNavigateToProfile = { navController.navigate(Screen.Profile.route) },
                onLoggedOut = { resetToLogin() }
            )
        }

        composable(route = Screen.WakeWordSettings.route) {
            WakeWordSettingsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Profile.route) {
            ProfileScreen(
                onNavigateBack = { navController.popBackStack() },
                onLoggedOut = { resetToLogin() }
            )
        }

        composable(route = Screen.History.route) {
            HistoryScreen(
                onNavigateToChat = { _ ->
                    navController.navigate(Screen.Chat.route)
                }
            )
        }

        composable(route = Screen.Memory.route) {
            MemoryScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Devices.route) {
            DeviceScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.VoiceIdentitySettings.route) {
            VoiceIdentitySettingsScreen(
                onNavigateBack = { navController.popBackStack() },
                onNavigateToEnrollment = { navController.navigate(Screen.VoiceEnrollment.route) },
                onNavigateToVerificationTest = { navController.navigate(Screen.VoiceVerificationTest.route) }
            )
        }

        composable(route = Screen.VoiceEnrollment.route) {
            VoiceEnrollmentScreen(
                navController = navController
            )
        }

        composable(route = Screen.VoiceVerificationTest.route) {
            VoiceVerificationTestScreen(
                navController = navController
            )
        }
    }
}
