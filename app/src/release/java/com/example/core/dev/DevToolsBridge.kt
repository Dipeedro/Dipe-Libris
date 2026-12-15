package com.example.core.dev

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import com.example.core.designsystem.WindowWidthClass
import com.example.core.di.AppContainer

object DevToolsBridge {
  const val isLabAvailable: Boolean = false

  @Composable
  fun devLabSectionTitle(): String = ""

  @Composable
  fun devLabEntryTitle(): String = ""

  @Composable
  fun devLabEntryDescription(): String = ""

  fun registerNavDestinations(
    navGraphBuilder: NavGraphBuilder,
    navController: NavHostController,
    container: AppContainer,
    widthClass: WindowWidthClass,
    topInsetPadding: Dp,
  ) {
    // Release builds do not expose dev tools.
  }

  fun navigateTo3dLab(navController: NavHostController) {
    // Release builds do not expose dev tools.
  }
}
