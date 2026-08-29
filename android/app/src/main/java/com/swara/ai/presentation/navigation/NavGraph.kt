package com.swara.ai.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.swara.ai.presentation.chat.ChatScreen
import com.swara.ai.presentation.home.HomeScreen
import com.swara.ai.presentation.onboarding.OnboardingScreen
import com.swara.ai.presentation.profile.ProfileScreen
import com.swara.ai.presentation.register.RegisterScreen
import com.swara.ai.presentation.history.HistoryScreen
import com.swara.ai.presentation.login.LoginScreen
import com.swara.ai.presentation.settings.SettingsScreen
import com.swara.ai.presentation.splash.SplashScreen
import com.swara.ai.presentation.memory.MemoryScreen
import com.swara.ai.presentation.device.DeviceScreen
import com.swara.ai.domain.system.BillingRepository
import com.swara.ai.domain.system.SystemIntentsRepository

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Onboarding : Screen("onboarding")
    object Login : Screen("login")
    object Register : Screen("register")
    object Home : Screen("home")
    object Chat : Screen("chat")
    object Settings : Screen("settings")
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
                }
            )
        }

        composable(route = Screen.Register.route) {
            RegisterScreen(
                onRegisterSuccess = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Register.route) { inclusive = true }
                    }
                },
                onNavigateToLogin = {
                    navController.navigate(Screen.Home.route)
                }
            )
        }

        composable(route = Screen.Home.route) {
            HomeScreen(
                onNavigateToChat = {
                    navController.navigate(Screen.Chat.route)
                },
                onNavigateToHistory = {
                    navController.navigate(Screen.History.route)
                },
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

        composable(route = Screen.Settings.route) {
            SettingsScreen(
                billingRepository = billingRepository,
                systemIntentsRepository = systemIntentsRepository,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.Profile.route) {
            ProfileScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.History.route) {
            HistoryScreen(
                onNavigateToChat = { convId -> 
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
            com.swara.ai.presentation.voiceidentity.VoiceIdentitySettingsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(route = Screen.VoiceEnrollment.route) {
            com.swara.ai.presentation.voiceidentity.VoiceEnrollmentScreen(
                navController = navController
            )
        }

        composable(route = Screen.VoiceVerificationTest.route) {
            com.swara.ai.presentation.voiceidentity.VoiceVerificationTestScreen(
                navController = navController
            )
        }
    }
}
