package com.example.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.Person
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.core.designsystem.components.DipeIcons
import kotlinx.serialization.Serializable

@Serializable data object HomeRoute

@Serializable data object LibraryRoute

@Serializable data object StatisticsRoute

@Serializable data object ProfileRoute

@Serializable data object SettingsRoute

@Serializable data class BookDetailRoute(val workId: Long)

@Serializable data class BookDiaryRoute(val workId: Long)

/** Author Detail keyed exclusively by the stable local contributor id. */
@Serializable data class AuthorDetailRoute(val contributorId: Long, val autoIdentify: Boolean = false)

@Serializable data class BookSearchRoute(val initialQuery: String? = null)

@Serializable data object IsbnScannerRoute

@Serializable data object VersionInfoRoute

@Serializable data object DevModeRoute

@Serializable data object DevCommitListRoute

@Serializable data class DevCommitDetailRoute(val seq: Int)

@Serializable data object DevBuildsRoute

/** Temporary read-only author diagnostic; remove after the investigation. */
@Serializable data object DevAuthorDiagnosticRoute

@Serializable
data class BookReviewRoute(
  val mode: String = "manual",
  val targetWorkId: Long = -1L,
  val prefill: String? = null,
)

enum class TopLevelDestination(
  val route: Any,
  val routeKey: String,
  @param:StringRes val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
) {
  HOME(
    route = HomeRoute,
    routeKey = "home",
    labelRes = R.string.nav_home,
    selectedIcon = Icons.Filled.AutoStories,
    unselectedIcon = DipeIcons.AutoStoriesOutlined,
  ),
  LIBRARY(
    route = LibraryRoute,
    routeKey = "library",
    labelRes = R.string.nav_library,
    selectedIcon = DipeIcons.BookshelfFilled,
    unselectedIcon = DipeIcons.BookshelfOutlined,
  ),
  STATISTICS(
    route = StatisticsRoute,
    routeKey = "statistics",
    labelRes = R.string.nav_statistics,
    selectedIcon = Icons.Filled.BarChart,
    unselectedIcon = DipeIcons.BarChartOutlined,
  ),
  PROFILE(
    route = ProfileRoute,
    routeKey = "profile",
    labelRes = R.string.nav_profile,
    selectedIcon = Icons.Filled.Person,
    unselectedIcon = Icons.Outlined.Person,
  ),
}
