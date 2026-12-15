package com.example.core.dev

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.example.R
import com.example.core.designsystem.WindowWidthClass
import com.example.core.di.AppContainer
import com.example.core.ui.dipeFactory
import com.example.feature.dev.BookStage3dLabScreen
import com.example.feature.dev.BookStage3dLabViewModel
import kotlinx.serialization.Serializable

@Serializable data object DevBook3dLabRoute

object DevToolsBridge {
  const val isLabAvailable: Boolean = true

  @Composable
  fun devLabSectionTitle(): String = stringResource(R.string.dev_section_title)

  @Composable
  fun devLabEntryTitle(): String = stringResource(R.string.dev_lab_entry_title)

  @Composable
  fun devLabEntryDescription(): String = stringResource(R.string.dev_lab_entry_desc)

  fun registerNavDestinations(
    navGraphBuilder: NavGraphBuilder,
    navController: NavHostController,
    container: AppContainer,
    widthClass: WindowWidthClass,
    topInsetPadding: Dp,
  ) {
    navGraphBuilder.composable<DevBook3dLabRoute> {
      val context = LocalContext.current
      val samplePhotoCoverUri =
        "android.resource://${context.packageName}/${R.drawable.img_dev_lab_photo_cover}"
      val labViewModel: BookStage3dLabViewModel =
        viewModel(
          factory =
            dipeFactory(container) {
              BookStage3dLabViewModel(
                libraryRepository = it.libraryRepository,
                samplePhotoCoverUri = samplePhotoCoverUri,
              )
            }
        )
      val uiState by labViewModel.uiState.collectAsStateWithLifecycle()
      BookStage3dLabScreen(
        uiState = uiState,
        widthClass = widthClass,
        topInsetPadding = topInsetPadding,
        onSelectModelType = labViewModel::selectModelType,
        onSelectLibraryBook = labViewModel::selectLibraryBook,
        onSelectLibraryEdition = labViewModel::selectLibraryEdition,
        onNavigateBack = { navController.popBackStack() },
      )
    }
  }

  fun navigateTo3dLab(navController: NavHostController) {
    navController.navigate(DevBook3dLabRoute) {
      launchSingleTop = true
    }
  }
}
