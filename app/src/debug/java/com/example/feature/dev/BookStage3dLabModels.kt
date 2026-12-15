package com.example.feature.dev

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.example.core.designsystem.components.BookStage3dPose
import com.example.core.designsystem.components.normalizeStageAngleDeg
import com.example.core.model.CatalogBook
import com.example.core.model.Edition

enum class BookLabModelType {
  TYPOGRAPHIC,
  PHOTO,
  LIBRARY_BOOK,
}

@Immutable
data class BookLabActiveBook(
  val modelType: BookLabModelType,
  val title: String,
  val author: String,
  val coverUri: String? = null,
  val fallbackCoverUris: List<String> = emptyList(),
  val publisherText: String? = null,
  val publicationYear: Int? = null,
  val totalPages: Int? = 320,
  val isFavorite: Boolean = false,
  val backArtworkKey: String? = null,
  val editionLabel: String? = null,
  val hasMissingLibraryCover: Boolean = false,
)

@Immutable
data class BookStage3dLabUiState(
  val modelType: BookLabModelType = BookLabModelType.TYPOGRAPHIC,
  val libraryBooks: List<CatalogBook> = emptyList(),
  val selectedWorkId: Long? = null,
  val selectedBookEditions: List<Edition> = emptyList(),
  val selectedEditionId: Long? = null,
  val activeBook: BookLabActiveBook,
) {
  val isLibraryEmpty: Boolean
    get() = modelType == BookLabModelType.LIBRARY_BOOK && libraryBooks.isEmpty()
}

@Stable
class BookStage3dLabCameraState(
  initialYawDeg: Float = DEFAULT_YAW_DEG,
  initialPitchDeg: Float = DEFAULT_PITCH_DEG,
  initialZoom: Float = DEFAULT_ZOOM,
) {
  var yawDeg by mutableFloatStateOf(normalizeStageAngleDeg(initialYawDeg))
    private set

  var pitchDeg by
    mutableFloatStateOf(
      initialPitchDeg.coerceIn(BookStage3dPose.MIN_PITCH_DEG, BookStage3dPose.MAX_PITCH_DEG)
    )
    private set

  var zoom by mutableFloatStateOf(initialZoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
    private set

  var panX by mutableFloatStateOf(0f)
    private set

  var panY by mutableFloatStateOf(0f)
    private set

  var isInteracting by mutableStateOf(false)
    internal set

  val pose: BookStage3dPose
    get() = BookStage3dPose(yawDeg = yawDeg, pitchDeg = pitchDeg)

  fun applyOrbitDrag(
    deltaPx: Offset,
    density: Float,
  ) {
    if (!deltaPx.x.isFinite() || !deltaPx.y.isFinite()) return
    val safeDensity = density.coerceAtLeast(1f)
    val zoomDamping = 1f + (zoom - 1f).coerceAtLeast(0f) * 0.28f
    val dxDp = deltaPx.x / safeDensity
    val dyDp = deltaPx.y / safeDensity

    yawDeg = normalizeStageAngleDeg(yawDeg - dxDp * (ORBIT_YAW_DEG_PER_DP / zoomDamping))
    pitchDeg =
      (pitchDeg + dyDp * (ORBIT_PITCH_DEG_PER_DP / zoomDamping)).coerceIn(
        BookStage3dPose.MIN_PITCH_DEG,
        BookStage3dPose.MAX_PITCH_DEG,
      )
  }

  fun applyPinchPan(
    zoomFactor: Float,
    panDelta: Offset,
    centroid: Offset,
    viewportSize: IntSize,
  ) {
    if (!zoomFactor.isFinite() || zoomFactor <= 0f) return
    val safePanDeltaX = if (panDelta.x.isFinite()) panDelta.x else 0f
    val safePanDeltaY = if (panDelta.y.isFinite()) panDelta.y else 0f

    val oldZoom = zoom
    val newZoom = (oldZoom * zoomFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
    val ratio = newZoom / oldZoom.coerceAtLeast(0.01f)

    val vpW = viewportSize.width.toFloat().coerceAtLeast(1f)
    val vpH = viewportSize.height.toFloat().coerceAtLeast(1f)
    val pivotX = vpW * 0.5f
    val pivotY = vpH * 0.47f
    val cRelX = (if (centroid.x.isFinite()) centroid.x else pivotX) - pivotX
    val cRelY = (if (centroid.y.isFinite()) centroid.y else pivotY) - pivotY

    val rawPanX = cRelX + safePanDeltaX - (cRelX - panX) * ratio
    val rawPanY = cRelY + safePanDeltaY - (cRelY - panY) * ratio

    val panEnvelope =
      ((newZoom - 0.95f) / 0.55f).coerceIn(0f, 1f) * 0.18f +
        (newZoom - 1f).coerceAtLeast(0f) * 0.38f
    val maxPanX = vpW * panEnvelope
    val maxPanY = vpH * panEnvelope

    zoom = newZoom
    panX = rawPanX.coerceIn(-maxPanX, maxPanX)
    panY = rawPanY.coerceIn(-maxPanY, maxPanY)
  }

  fun snapReset() {
    yawDeg = DEFAULT_YAW_DEG
    pitchDeg = DEFAULT_PITCH_DEG
    zoom = DEFAULT_ZOOM
    panX = 0f
    panY = 0f
  }

  suspend fun reset(reduceMotion: Boolean) {
    if (reduceMotion) {
      snapReset()
      return
    }
    val startYaw = yawDeg
    val startPitch = pitchDeg
    val startZoom = zoom
    val startPanX = panX
    val startPanY = panY
    val shortestYawDelta = ((DEFAULT_YAW_DEG - startYaw + 540f) % 360f) - 180f

    if (
      kotlin.math.abs(shortestYawDelta) < 0.2f &&
        kotlin.math.abs(DEFAULT_PITCH_DEG - startPitch) < 0.2f &&
        kotlin.math.abs(DEFAULT_ZOOM - startZoom) < 0.005f &&
        kotlin.math.abs(startPanX) < 0.5f &&
        kotlin.math.abs(startPanY) < 0.5f
    ) {
      snapReset()
      return
    }

    val progress = Animatable(0f)
    progress.animateTo(
      targetValue = 1f,
      animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
    ) {
      val t = value
      yawDeg = normalizeStageAngleDeg(startYaw + shortestYawDelta * t)
      pitchDeg = startPitch + (DEFAULT_PITCH_DEG - startPitch) * t
      zoom = startZoom + (DEFAULT_ZOOM - startZoom) * t
      panX = startPanX * (1f - t)
      panY = startPanY * (1f - t)
    }
    snapReset()
  }

  companion object {
    val DEFAULT_YAW_DEG: Float = normalizeStageAngleDeg(BookStage3dPose.DEFAULT_YAW_DEG)
    const val DEFAULT_PITCH_DEG: Float = BookStage3dPose.DEFAULT_PITCH_DEG
    const val DEFAULT_ZOOM: Float = 1.0f
    const val MIN_ZOOM: Float = 0.65f
    const val MAX_ZOOM: Float = 4.0f
    private const val ORBIT_YAW_DEG_PER_DP: Float = 0.72f
    private const val ORBIT_PITCH_DEG_PER_DP: Float = 0.28f
  }
}

@Composable
fun rememberBookStage3dLabCameraState(): BookStage3dLabCameraState =
  remember { BookStage3dLabCameraState() }
