package com.example.navigation

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class HomeFinishedNavigationTest {
  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun finishedFeaturedBookLandsInLibraryAndHomeTabDoesNotRestoreDetail() {
    composeTestRule.setContent {
      val navController = rememberNavController()
      NavHost(navController = navController, startDestination = HomeRoute) {
        composable<HomeRoute> {
          Text("Home atualizada")
          Button(onClick = { navController.navigate(BookDetailRoute(workId = 42L)) }) {
            Text("Abrir destaque")
          }
        }
        composable<BookDetailRoute> {
          Text("Detalhe do livro concluído")
          Button(onClick = { navController.navigateToLibraryFromFinishedHomeDetail() }) {
            Text("Voltar para a Biblioteca")
          }
        }
        composable<LibraryRoute> {
          Text("Biblioteca em grade")
          Button(onClick = { navController.navigateToTopLevelDestination(HomeRoute) }) {
            Text("Tocar na Home")
          }
        }
      }
    }

    composeTestRule.onNodeWithText("Abrir destaque").performClick()
    composeTestRule.onNodeWithText("Detalhe do livro concluído").assertIsDisplayed()

    composeTestRule.onNodeWithText("Voltar para a Biblioteca").performClick()
    composeTestRule.onNodeWithText("Biblioteca em grade").assertIsDisplayed()

    composeTestRule.onNodeWithText("Tocar na Home").performClick()
    composeTestRule.onNodeWithText("Home atualizada").assertIsDisplayed()
    composeTestRule.onNodeWithText("Detalhe do livro concluído").assertDoesNotExist()
  }
}
