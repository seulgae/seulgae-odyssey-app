package com.seulgae.odyssey.app.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.seulgae.odyssey.app.ai.ui.FeedbackScreen
import com.seulgae.odyssey.app.ai.ui.ImportScreen
import com.seulgae.odyssey.app.reward.ui.RewardScreen
import com.seulgae.odyssey.app.settings.ui.SettingsScreen
import com.seulgae.odyssey.app.todo.ui.PlannerScreen
import com.seulgae.odyssey.app.todo.ui.TodayScreen

/** 화면 경로 상수 */
object Routes {
    const val TODAY = "today"
    const val PLANNER = "planner"
    const val REWARD = "reward"
    const val SETTINGS = "settings"
    const val FEEDBACK = "feedback"
    const val IMPORT = "import"
}

private class TabItem(val route: String, val label: String)

private val tabs = listOf(
    TabItem(Routes.TODAY, "오늘"),
    TabItem(Routes.PLANNER, "플래너"),
    TabItem(Routes.REWARD, "적립"),
)

/** 하단 탭 3개(오늘/플래너/적립)와 설정 화면을 잇는 내비게이션. */
@Composable
fun OdysseyNavHost(
    navController: NavHostController = rememberNavController(),
    openToday: Boolean = false,
    onOpenTodayHandled: () -> Unit = {},
) {
    // 아침 요약 알림을 눌러 들어오면 오늘 화면으로 이동한다.
    LaunchedEffect(openToday) {
        if (openToday) {
            navController.navigate(Routes.TODAY) {
                popUpTo(navController.graph.findStartDestination().id)
                launchSingleTop = true
            }
            onOpenTodayHandled()
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTabs = currentRoute != Routes.SETTINGS && currentRoute != Routes.FEEDBACK &&
        currentRoute != Routes.IMPORT

    Scaffold(
        // 안쪽 화면의 Scaffold가 상태 표시줄 여백을 처리하므로 바깥에서는 중복해 주지 않는다.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showTabs) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {},
                            alwaysShowLabel = true,
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.TODAY,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            composable(Routes.TODAY) {
                TodayScreen(
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenFeedback = { navController.navigate(Routes.FEEDBACK) },
                    onOpenImport = { navController.navigate(Routes.IMPORT) },
                )
            }
            composable(Routes.PLANNER) {
                PlannerScreen(
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenFeedback = { navController.navigate(Routes.FEEDBACK) },
                    onOpenImport = { navController.navigate(Routes.IMPORT) },
                )
            }
            composable(Routes.REWARD) {
                RewardScreen(onOpenSettings = { navController.navigate(Routes.SETTINGS) })
            }
            composable(Routes.FEEDBACK) {
                FeedbackScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.IMPORT) {
                ImportScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
