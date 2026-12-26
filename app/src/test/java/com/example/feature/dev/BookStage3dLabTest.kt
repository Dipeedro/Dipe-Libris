package com.example.feature.dev

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import coil.ImageLoader
import com.example.R
import com.example.core.data.local.db.DipeLibrisDatabase
import com.example.core.data.local.preferences.UserPreferences
import com.example.core.data.repository.RoomLibraryRepository
import com.example.core.designsystem.DipeLibrisTheme
import com.example.core.designsystem.WindowWidthClass
import com.example.core.designsystem.components.BookStage3dPose
import com.example.core.dev.DevToolsBridge
import com.example.core.model.AppThemeMode
import com.example.core.model.CopyMediaType
import com.example.core.model.EditionFormat
import com.example.core.model.ReadingStatus
import com.example.feature.settings.SettingsScreen
import com.example.navigation.TopLevelDestination
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookStage3dLabTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: DipeLibrisDatabase
  private lateinit var libraryRepo: RoomLibraryRepository
  private val tempFiles = mutableListOf<File>()

  @OptIn(ExperimentalCoroutinesApi::class)
  @Before
  fun setup() {
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, DipeLibrisDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    libraryRepo =
      RoomLibraryRepository(
        bookDao = db.bookDao(),
        shelfDao = db.shelfDao(),
        editionDao = db.editionDao(),
        copyDao = db.copyDao(),
        readingJourneyDao = db.readingJourneyDao(),
        database = db,
      )
    Coil.setImageLoader(
      ImageLoader.Builder(context)
        .allowHardware(false)
        .dispatcher(Dispatchers.Unconfined)
        .build()
    )
  }

  @After
  fun tearDown() {
    db.close()
    tempFiles.forEach { runCatching { it.delete() } }
    tempFiles.clear()
    Coil.reset()
  }

  private fun sampleResourceUri(): String =
    "android.resource://${context.packageName}/${R.drawable.img_dev_lab_photo_cover}"

  private fun createSolidCoverFile(
    r: Int,
    g: Int,
    b: Int,
    width: Int = 240,
    height: Int = 360,
  ): File {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val p = Paint().apply { color = AndroidColor.rgb(r, g, b) }
    c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
    val file = File(context.cacheDir, "lab_test_cover_${System.nanoTime()}.png")
    FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
    bmp.recycle()
    tempFiles.add(file)
    return file
  }

  private fun captureRegionBitmap(
    hostView: View,
    boundsInRoot: Rect,
  ): Bitmap {
    lateinit var cropped: Bitmap
    composeTestRule.runOnUiThread {
      val w = hostView.width.coerceAtLeast(1)
      val h = hostView.height.coerceAtLeast(1)
      val full = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
      hostView.draw(AndroidCanvas(full))
      val left = boundsInRoot.left.roundToInt().coerceIn(0, w - 1)
      val top = boundsInRoot.top.roundToInt().coerceIn(0, h - 1)
      val cropW = boundsInRoot.width.roundToInt().coerceIn(1, w - left)
      val cropH = boundsInRoot.height.roundToInt().coerceIn(1, h - top)
      cropped = Bitmap.createBitmap(full, left, top, cropW, cropH)
      full.recycle()
    }
    return cropped
  }

  private fun countDiffPixels(a: Bitmap, b: Bitmap): Int {
    val w = minOf(a.width, b.width)
    val h = minOf(a.height, b.height)
    var diffs = 0
    for (y in 0 until h step 2) {
      for (x in 0 until w step 2) {
        if (a.getPixel(x, y) != b.getPixel(x, y)) diffs++
      }
    }
    return diffs
  }

  @Test
  fun singleFingerOrbitRotatesFreelyAcross360DegreesAndPitchWithoutInversion() {
    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())
    val cameraState = BookStage3dLabCameraState()

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(modifier = Modifier.size(390.dp, 780.dp)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
            cameraState = cameraState,
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Initial pose matches default 3/4 view (332° yaw, +15° pitch)
    assertEquals(332f, cameraState.yawDeg, 0.1f)
    assertEquals(15f, cameraState.pitchDeg, 0.1f)

    // Drag across more than 360 degrees horizontally to confirm no 180-degree limit and clean wrap
    val yawTrail = mutableListOf(cameraState.yawDeg)
    repeat(10) {
      composeTestRule.onNodeWithTag("lab_3d_viewport").performTouchInput {
        down(center)
        moveBy(Offset(-140f, 0f))
        up()
      }
      composeTestRule.waitForIdle()
      yawTrail.add(cameraState.yawDeg)
    }
    val reachedBackQuarter = yawTrail.any { it in 140f..220f }
    val reachedSpineQuarter = yawTrail.any { it in 230f..310f }
    val reachedForeQuarter = yawTrail.any { it in 40f..130f }
    assertTrue("Expected yaw trail to visit fore-edge region: $yawTrail", reachedForeQuarter)
    assertTrue("Expected yaw trail to visit back-cover region: $yawTrail", reachedBackQuarter)
    assertTrue("Expected yaw trail to visit spine region: $yawTrail", reachedSpineQuarter)

    // Rotate to back view (~180°) and verify vertical pitch drag works identically without inversion
    cameraState.snapReset()
    composeTestRule.waitForIdle()
    // Apply direct drag to reach back cover (~180°)
    composeTestRule.onNodeWithTag("lab_3d_viewport").performTouchInput {
      down(center)
      moveBy(Offset(320f, 0f))
      up()
    }
    composeTestRule.waitForIdle()
    val pitchBeforeDownDrag = cameraState.pitchDeg
    composeTestRule.onNodeWithTag("lab_3d_viewport").performTouchInput {
      down(center)
      moveBy(Offset(0f, -120f))
      up()
    }
    composeTestRule.waitForIdle()
    assertTrue(
      "Dragging up should lower pitch cleanly even near back/side angles ($pitchBeforeDownDrag -> ${cameraState.pitchDeg})",
      cameraState.pitchDeg < pitchBeforeDownDrag,
    )
    assertTrue(cameraState.pitchDeg in BookStage3dPose.MIN_PITCH_DEG..BookStage3dPose.MAX_PITCH_DEG)

    // Verify finger release stops immediately with zero drift after waiting
    val yawAtRelease = cameraState.yawDeg
    val pitchAtRelease = cameraState.pitchDeg
    composeTestRule.mainClock.advanceTimeBy(300L)
    composeTestRule.waitForIdle()
    assertEquals(yawAtRelease, cameraState.yawDeg, 0.001f)
    assertEquals(pitchAtRelease, cameraState.pitchDeg, 0.001f)
  }

  @Test
  fun twoFingerPinchZoomPanAndLiftTransitionProduceNoJump() {
    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())
    val cameraState = BookStage3dLabCameraState()

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(modifier = Modifier.size(400.dp, 800.dp)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
            cameraState = cameraState,
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Pinch out to zoom in + pan centroid simultaneously
    composeTestRule.onNodeWithTag("lab_3d_viewport").performTouchInput {
      val p0Start = Offset(centerX - 45f, centerY)
      val p1Start = Offset(centerX + 45f, centerY)
      down(0, p0Start)
      down(1, p1Start)
      moveTo(0, Offset(centerX - 135f, centerY - 20f))
      moveTo(1, Offset(centerX + 135f, centerY - 20f))
      // Lift pointer 1 (2 -> 1 transition): must NOT cause an orbit yaw/pitch spike
      up(1)
      moveTo(0, Offset(centerX - 135f, centerY - 20f))
      up(0)
    }
    composeTestRule.waitForIdle()

    assertTrue("Expected pinch to zoom in above 1.5x, was ${cameraState.zoom}", cameraState.zoom > 1.5f)
    assertTrue("Zoom must respect max bound", cameraState.zoom <= BookStage3dLabCameraState.MAX_ZOOM)
    assertEquals(
      "2->1 finger lift must preserve yaw without jumping",
      BookStage3dLabCameraState.DEFAULT_YAW_DEG,
      cameraState.yawDeg,
      0.5f,
    )

    // Verify telemetry readout reflects updated zoom
    composeTestRule
      .onNodeWithTag("lab_telemetry_zoom")
      .assertIsDisplayed()

    // Verify pan clamping via model math even under extreme pan deltas
    cameraState.applyPinchPan(
      zoomFactor = 10f,
      panDelta = Offset(9999f, -9999f),
      centroid = Offset(200f, 400f),
      viewportSize = IntSize(400, 800),
    )
    assertEquals(BookStage3dLabCameraState.MAX_ZOOM, cameraState.zoom, 0.001f)
    assertTrue(abs(cameraState.panX) <= 400f * 1.4f)
    assertTrue(abs(cameraState.panY) <= 800f * 1.4f)

    // Pinch in beyond lower limit clamps cleanly at MIN_ZOOM and re-centers pan
    cameraState.applyPinchPan(
      zoomFactor = 0.05f,
      panDelta = Offset(100f, 100f),
      centroid = Offset(200f, 400f),
      viewportSize = IntSize(400, 800),
    )
    assertEquals(BookStage3dLabCameraState.MIN_ZOOM, cameraState.zoom, 0.001f)
    assertEquals(0f, cameraState.panX, 0.001f)
    assertEquals(0f, cameraState.panY, 0.001f)

    // Reset button restores default 3/4 pose and 1.0x zoom
    cameraState.applyOrbitDrag(deltaPx = Offset(120f, 80f), density = 1f)
    composeTestRule.onNodeWithTag("lab_reset_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(BookStage3dLabCameraState.DEFAULT_YAW_DEG, cameraState.yawDeg, 0.01f)
    assertEquals(BookStage3dLabCameraState.DEFAULT_PITCH_DEG, cameraState.pitchDeg, 0.01f)
    assertEquals(BookStage3dLabCameraState.DEFAULT_ZOOM, cameraState.zoom, 0.01f)
    assertEquals(0f, cameraState.panX, 0.01f)
    assertEquals(0f, cameraState.panY, 0.01f)
  }

  @Test
  fun modelSwitchingLoadsTypographicPhotoAndRealLibraryBookEditionsReadOnly() {
    val edition1Cover = createSolidCoverFile(r = 185, g = 45, b = 45)
    val edition2Cover = createSolidCoverFile(r = 30, g = 92, b = 195)

    val workWithEditionsId: Long
    val edition2Id: Long
    val workWithoutCoverId: Long
    runBlocking {
      workWithEditionsId =
        libraryRepo.addBook(
          title = "Memórias Póstumas de Brás Cubas",
          author = "Machado de Assis",
          totalPages = 320,
          publicationYear = 1881,
          editionNote = "Editora Ática",
          status = ReadingStatus.READING,
          coverUri = edition1Cover.toURI().toString(),
          format = EditionFormat.HARDCOVER,
          copyMediaType = CopyMediaType.PHYSICAL,
        )
      edition2Id =
        libraryRepo.addEdition(
          workId = workWithEditionsId,
          publisherOrNote = "Penguin Companhia",
          publicationYear = 2014,
          totalPages = 512,
          isbn = "9788563560919",
          coverUri = edition2Cover.toURI().toString(),
          language = "pt",
          format = EditionFormat.PAPERBACK,
          translator = null,
          setAsPrimary = false,
          alsoCreateCopy = false,
        )
      workWithoutCoverId =
        libraryRepo.addBook(
          title = "Dom Casmurro Sem Capa",
          author = "Machado de Assis",
          totalPages = 256,
          publicationYear = 1899,
          editionNote = "Domínio Público",
          status = ReadingStatus.UNREAD,
          coverUri = null,
        )
    }

    val initialCount = runBlocking { libraryRepo.observeAllBooks().first().size }
    assertEquals(2, initialCount)

    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      DipeLibrisTheme(themeMode = AppThemeMode.SEPIA, userReduceMotion = true) {
        Box(modifier = Modifier.size(412.dp, 840.dp)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Starts on Typographic model
    composeTestRule.onNodeWithText("Grande Sertão: Veredas").assertIsDisplayed()

    // Switch to Photographic sample (loads drawable via Coil)
    composeTestRule.onNodeWithTag("lab_model_photo").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("O Mapa das Sombras").assertIsDisplayed()
    assertEquals(sampleResourceUri(), vm.uiState.value.activeBook.coverUri)

    // Switch to Real Library Book -> picks first real book in library
    composeTestRule.waitUntil(timeoutMillis = 3_000L) {
      vm.uiState.value.libraryBooks.size == 2
    }
    composeTestRule.onNodeWithTag("lab_model_library").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3_000L) {
      composeTestRule.onAllNodesWithTag("lab_choose_book_button").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("lab_choose_book_button").performClick()
    composeTestRule.waitForIdle()

    // Pick work with multiple editions, then pick edition 2 (512 pages)
    composeTestRule.onNodeWithTag("lab_picker_book_$workWithEditionsId").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3_000L) {
      composeTestRule.onAllNodesWithTag("lab_picker_edition_$edition2Id").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("lab_picker_edition_$edition2Id").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3_000L) {
      vm.uiState.value.activeBook.totalPages == 512
    }
    composeTestRule.waitForIdle()

    val activeAfterEdition2 = vm.uiState.value.activeBook
    assertEquals("Memórias Póstumas de Brás Cubas", activeAfterEdition2.title)
    assertEquals(512, activeAfterEdition2.totalPages)
    assertEquals(edition2Cover.toURI().toString(), activeAfterEdition2.coverUri)
    assertFalse(activeAfterEdition2.hasMissingLibraryCover)

    // Pick book without cover image -> gracefully falls back to typographic cover
    composeTestRule.onNodeWithTag("lab_choose_book_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_picker_book_$workWithoutCoverId").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3_000L) {
      vm.uiState.value.activeBook.title == "Dom Casmurro Sem Capa"
    }
    composeTestRule.onNodeWithTag("lab_picker_close_button").performClick()
    composeTestRule.waitForIdle()

    val activeWithoutCover = vm.uiState.value.activeBook
    assertEquals("Dom Casmurro Sem Capa", activeWithoutCover.title)
    assertTrue(activeWithoutCover.hasMissingLibraryCover)
    composeTestRule.onNodeWithTag("lab_cinematic_book_3d_stage").assertIsDisplayed()

    // Confirm Lab is strictly read-only and did not insert/modify library works
    val finalCount = runBlocking { libraryRepo.observeAllBooks().first().size }
    assertEquals(initialCount, finalCount)
  }

  @Test
  fun emptyLibraryShowsHelpfulFallbackAndMissingCoverRendersSafely() {
    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(modifier = Modifier.size(390.dp, 780.dp)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("lab_model_library").performClick()
    composeTestRule.waitUntil(timeoutMillis = 3_000L) {
      composeTestRule.onAllNodesWithTag("lab_empty_library_card").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("lab_empty_library_card").assertIsDisplayed()

    // Can still switch cleanly back to photographic sample
    composeTestRule.onNodeWithTag("lab_model_photo").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_cinematic_book_3d_stage").assertIsDisplayed()
  }

  @Test
  fun controlsHideRestoreAndWireframeOverlayRenderContinuouslyAcrossAngles() {
    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())
    val cameraState = BookStage3dLabCameraState()
    lateinit var hostView: View
    var stageBounds = Rect.Zero

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      hostView = LocalView.current
      DipeLibrisTheme(themeMode = AppThemeMode.INK, userReduceMotion = true) {
        Box(modifier = Modifier.size(400.dp, 720.dp)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
            cameraState = cameraState,
            modifier =
              Modifier.onGloballyPositioned { coords ->
                stageBounds = coords.boundsInRoot()
              },
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Switch to photographic model so Coil loads the real asset in debug res
    composeTestRule.onNodeWithTag("lab_model_photo").performClick()
    composeTestRule.waitForIdle()

    // Hide all controls -> only book stage + restore button remain
    composeTestRule.onNodeWithTag("lab_hide_controls_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(0, composeTestRule.onAllNodesWithTag("lab_reset_button").fetchSemanticsNodes().size)
    composeTestRule.onNodeWithTag("lab_show_controls_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("lab_cinematic_book_3d_stage").assertIsDisplayed()

    val cleanBookOnlyBitmap = captureRegionBitmap(hostView, stageBounds)

    // Restore controls and enable wireframe overlay
    composeTestRule.onNodeWithTag("lab_show_controls_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_reset_button").assertIsDisplayed()

    composeTestRule.onNodeWithTag("lab_wireframe_toggle").performClick()
    composeTestRule.waitForIdle()
    val wireframeBitmap = captureRegionBitmap(hostView, stageBounds)
    assertTrue(
      "Wireframe overlay should visually annotate geometry without breaking rendering",
      countDiffPixels(cleanBookOnlyBitmap, wireframeBitmap) > 20,
    )

    // Verify rendering stays healthy at front (0°), fore (90°), back (180°), spine (270°)
    listOf(0f, 90f, 180f, 270f).forEach { targetYaw ->
      cameraState.snapReset()
      val delta = ((332f - targetYaw) / 0.72f)
      cameraState.applyOrbitDrag(deltaPx = Offset(delta, 0f), density = 1f)
      composeTestRule.waitForIdle()
      val snap = captureRegionBitmap(hostView, stageBounds)
      assertTrue(snap.width > 100 && snap.height > 100)
      snap.recycle()
    }

    cleanBookOnlyBitmap.recycle()
    wireframeBitmap.recycle()
  }

  @Test
  fun responsiveLayoutsAndAccessibilityTouchTargetsMeetStandards() {
    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())
    var screenSize by mutableStateOf(Pair(360.dp, 760.dp))
    var widthClass by mutableStateOf(WindowWidthClass.COMPACT)
    var densityPx by mutableStateOf(1f)

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      densityPx = LocalDensity.current.density
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(modifier = Modifier.size(screenSize.first, screenSize.second)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = widthClass,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
          )
        }
      }
    }

    val configurations =
      listOf(
        Triple(360.dp, 760.dp, WindowWidthClass.COMPACT), // Phone portrait
        Triple(760.dp, 360.dp, WindowWidthClass.MEDIUM), // Phone landscape
        Triple(1024.dp, 720.dp, WindowWidthClass.EXPANDED), // Tablet landscape
      )

    configurations.forEach { (w, h, wc) ->
      screenSize = w to h
      widthClass = wc
      composeTestRule.waitForIdle()

      composeTestRule.onNodeWithTag("lab_3d_viewport").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_cinematic_book_3d_stage").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_reset_button").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_wireframe_toggle").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_hide_controls_button").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_model_typographic").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_model_photo").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_model_library").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_cloth_hue_slider").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_cloth_patina_slider").assertIsDisplayed()
      composeTestRule.onNodeWithTag("lab_material_reset_button").assertIsDisplayed()

      listOf(
        "lab_back_button",
        "lab_reset_button",
        "lab_wireframe_toggle",
        "lab_hide_controls_button",
        "lab_material_reset_button",
      ).forEach { tag ->
        val bounds = composeTestRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        assertTrue(
          "Expected $tag width >= 48dp in ${w}x$h (was ${bounds.right - bounds.left})",
          (bounds.right - bounds.left) >= 47.9.dp,
        )
        assertTrue(
          "Expected $tag height >= 48dp in ${w}x$h (was ${bounds.bottom - bounds.top})",
          (bounds.bottom - bounds.top) >= 47.9.dp,
        )
      }
    }
  }

  @Test
  fun settingsEntryIsVisibleOnlyWhenDevLabCallbackProvidedAndAbsentFromTopLevelNav() {
    assertTrue(DevToolsBridge.isLabAvailable)
    assertFalse(TopLevelDestination.entries.any { it.routeKey.contains("lab", ignoreCase = true) })

    var onOpenCallback: (() -> Unit)? by mutableStateOf(null)
    var openCount = 0
    onOpenCallback = { openCount++ }

    composeTestRule.setContent {
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        SettingsScreen(
          preferences = UserPreferences(),
          widthClass = WindowWidthClass.COMPACT,
          onSelectLanguage = {},
          onSelectTheme = {},
          onSelectDefaultLibraryView = {},
          onToggleReduceMotion = {},
          onNavigateBack = {},
          onOpen3dLab = onOpenCallback,
        )
      }
    }
    composeTestRule.waitForIdle()

    composeTestRule
      .onNodeWithTag("settings_lazy_column")
      .performScrollToNode(hasTestTag("settings_open_3d_lab"))
    composeTestRule.onNodeWithTag("settings_open_3d_lab").assertIsDisplayed().performClick()
    assertEquals(1, openCount)

    // When callback is null (e.g. non-dev/release path), the Dev Lab entry does not exist
    onOpenCallback = null
    composeTestRule.waitForIdle()
    assertEquals(
      0,
      composeTestRule.onAllNodesWithTag("settings_open_3d_lab").fetchSemanticsNodes().size,
    )
  }

  @Test
  fun formationAnimationEasingIsEaseInOutAndDurationsAreOneTwoPointFiveThreeSeconds() {
    // Exact endpoints, clamped outside, NaN safe.
    assertEquals(0f, labFormationEasedFraction(0f), 0f)
    assertEquals(1f, labFormationEasedFraction(1f), 0f)
    assertEquals(0f, labFormationEasedFraction(-0.5f), 0f)
    assertEquals(1f, labFormationEasedFraction(1.5f), 0f)
    assertEquals(0f, labFormationEasedFraction(Float.NaN), 0f)
    // Ease-in: slower than linear early; ease-out: ahead of linear late;
    // symmetric around the midpoint; strictly monotonic in between.
    assertTrue(labFormationEasedFraction(0.25f) < 0.25f)
    assertTrue(labFormationEasedFraction(0.75f) > 0.75f)
    assertEquals(0.5f, labFormationEasedFraction(0.5f), 0.001f)
    var previous = 0f
    for (step in 1..100) {
      val eased = labFormationEasedFraction(step / 100f)
      assertTrue("easing must be monotonic at $step", eased > previous)
      previous = eased
    }
    assertEquals(1f, previous, 0f)
    // Near-zero velocity at both ends: first/last 1% of time moves far
    // less than 1% of progress, so there is no speed jump.
    assertTrue(labFormationEasedFraction(0.01f) < 0.002f)
    assertTrue(1f - labFormationEasedFraction(0.99f) < 0.002f)

    assertEquals(listOf(1_000, 2_500, 3_000), LabFormationDurationOptionsMs)
    assertEquals(2_500, LabFormationDefaultDurationMs)
    assertEquals(1_000, normalizeLabFormationDurationMs(1_000))
    assertEquals(2_500, normalizeLabFormationDurationMs(2_500))
    assertEquals(3_000, normalizeLabFormationDurationMs(3_000))
    // Legacy saved whole seconds migrate: 1s/3s keep their meaning, the old
    // 2s middle option becomes the 2.5s sweet spot, retired 4/5/6s and
    // invalid values fall back to the 2.5s default.
    assertEquals(1_000, normalizeLabFormationDurationMs(1))
    assertEquals(2_500, normalizeLabFormationDurationMs(2))
    assertEquals(3_000, normalizeLabFormationDurationMs(3))
    assertEquals(2_500, normalizeLabFormationDurationMs(4))
    assertEquals(2_500, normalizeLabFormationDurationMs(5))
    assertEquals(2_500, normalizeLabFormationDurationMs(6))
    assertEquals(2_500, normalizeLabFormationDurationMs(0))
    assertEquals(2_500, normalizeLabFormationDurationMs(-1))
    assertEquals("1s", labFormationDurationLabel(1_000, java.util.Locale.US))
    assertEquals("2.5s", labFormationDurationLabel(2_500, java.util.Locale.US))
    assertEquals("3s", labFormationDurationLabel(3_000, java.util.Locale.US))
    assertEquals(
      "2,5s",
      labFormationDurationLabel(2_500, java.util.Locale.forLanguageTag("pt-BR")),
    )
  }

  @Test
  fun formationControlsScrubShortcutAnimateAndStop() {
    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())
    val cameraState = BookStage3dLabCameraState()

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(modifier = Modifier.size(412.dp, 860.dp)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
            cameraState = cameraState,
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Default is the complete book with the formation section collapsed (so
    // the HUD keeps the viewport center free for orbit); expand, then
    // shortcuts and slider scrub the same state.
    composeTestRule.onNodeWithTag("lab_formation_value").assertTextEquals("100%")
    composeTestRule.onNodeWithTag("lab_formation_expand_toggle").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_formation_shortcut_0").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_formation_value").assertTextEquals("0%")

    composeTestRule.onNodeWithTag("lab_formation_slider").performSemanticsAction(SemanticsActions.SetProgress) {
      it(0.25f)
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_formation_value").assertTextEquals("25%")

    composeTestRule.onNodeWithTag("lab_formation_shortcut_50").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_formation_value").assertTextEquals("50%")

    // Duration options are 1/2.5/3s only, with 2.5s selected by default;
    // play animates from the scrubbed state and stop freezes it.
    composeTestRule.onNodeWithTag("lab_formation_duration_1000").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("lab_formation_duration_2500")
      .assertIsDisplayed()
      .assertIsSelected()
    composeTestRule.onNodeWithTag("lab_formation_duration_3000").assertIsDisplayed()
    assertEquals(
      0,
      composeTestRule.onAllNodesWithTag("lab_formation_duration_2000").fetchSemanticsNodes().size,
    )
    assertEquals(
      0,
      composeTestRule.onAllNodesWithTag("lab_formation_duration_4000").fetchSemanticsNodes().size,
    )
    composeTestRule.onNodeWithTag("lab_formation_duration_3000").performClick()
    composeTestRule.onNodeWithTag("lab_formation_shortcut_0").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_formation_value").assertTextEquals("0%")
    // Freeze the test clock so waitForIdle does not fast-forward the whole
    // 3s formation before the stop assertion can observe it mid-flight.
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.onNodeWithTag("lab_formation_play").assertIsEnabled().performClick()
    composeTestRule.mainClock.advanceTimeBy(1_000)
    composeTestRule.onNodeWithTag("lab_formation_stop").assertIsEnabled()
    val duringText =
      composeTestRule.onNodeWithTag("lab_formation_value").fetchSemanticsNode().config[
        androidx.compose.ui.semantics.SemanticsProperties.Text
      ].first().text
    assertTrue("formation should advance, was $duringText", duringText != "0%")
    composeTestRule.onNodeWithTag("lab_formation_stop").performClick()
    composeTestRule.waitForIdle()
    val stoppedText =
      composeTestRule.onNodeWithTag("lab_formation_value").fetchSemanticsNode().config[
        androidx.compose.ui.semantics.SemanticsProperties.Text
      ].first().text
    composeTestRule.mainClock.advanceTimeBy(1_000)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_formation_value").assertTextEquals(stoppedText)

    // Reverse returns toward the flat cover.
    composeTestRule.onNodeWithTag("lab_formation_shortcut_100").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_formation_reverse").assertIsEnabled().performClick()
    composeTestRule.mainClock.advanceTimeBy(500)
    composeTestRule.onNodeWithTag("lab_formation_stop").assertIsEnabled().performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun materialControlsUpdateReadoutsBookSwitchingAndResetWithoutPersisting() {
    val vm = BookStage3dLabViewModel(libraryRepo, sampleResourceUri())
    val cameraState = BookStage3dLabCameraState()
    lateinit var hostView: View
    var stageBounds = Rect.Zero

    composeTestRule.setContent {
      val uiState by vm.uiState.collectAsStateWithLifecycle()
      hostView = LocalView.current
      DipeLibrisTheme(themeMode = AppThemeMode.PAPER, userReduceMotion = true) {
        Box(modifier = Modifier.size(412.dp, 860.dp)) {
          BookStage3dLabScreen(
            uiState = uiState,
            widthClass = WindowWidthClass.COMPACT,
            onSelectModelType = vm::selectModelType,
            onSelectLibraryBook = vm::selectLibraryBook,
            onSelectLibraryEdition = vm::selectLibraryEdition,
            onNavigateBack = {},
            cameraState = cameraState,
            modifier = Modifier.onGloballyPositioned { stageBounds = it.boundsInRoot() },
          )
        }
      }
    }
    composeTestRule.waitForIdle()

    // Defaults: Hue 0°, Patina 100%, Reset material disabled
    composeTestRule.onNodeWithTag("lab_cloth_hue_value").assertTextEquals("0°")
    composeTestRule.onNodeWithTag("lab_cloth_patina_value").assertTextEquals("100%")
    composeTestRule.onNodeWithTag("lab_material_reset_button").assertIsNotEnabled()

    // Move camera first to verify Reset material never resets camera pose
    cameraState.applyOrbitDrag(deltaPx = Offset(80f, 30f), density = 1f)
    composeTestRule.waitForIdle()
    val orbitYaw = cameraState.yawDeg

    val baseBitmap = captureRegionBitmap(hostView, stageBounds)

    // Adjust Hue to 120° and Patina to 200%
    composeTestRule.onNodeWithTag("lab_cloth_hue_slider").performSemanticsAction(SemanticsActions.SetProgress) {
      it(120f)
    }
    composeTestRule.onNodeWithTag("lab_cloth_patina_slider").performSemanticsAction(SemanticsActions.SetProgress) {
      it(2f)
    }
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("lab_cloth_hue_value").assertTextEquals("120°")
    composeTestRule.onNodeWithTag("lab_cloth_patina_value").assertTextEquals("200%")
    composeTestRule.onNodeWithTag("lab_material_reset_button").assertIsEnabled()

    val modifiedBitmap = captureRegionBitmap(hostView, stageBounds)
    assertTrue(
      "Live Hue + Patina sliders must visibly update rendered pixels",
      countDiffPixels(baseBitmap, modifiedBitmap) > 300,
    )

    // Switch book model (Typographic -> Photo -> Typographic)
    composeTestRule.onNodeWithTag("lab_model_photo").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_cinematic_book_3d_stage").assertIsDisplayed()
    composeTestRule.onNodeWithTag("lab_model_typographic").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_cloth_hue_value").assertTextEquals("120°")
    composeTestRule.onNodeWithTag("lab_cloth_patina_value").assertTextEquals("200%")

    // Reset material restores 0° & 100% while keeping camera orbit untouched
    composeTestRule.onNodeWithTag("lab_material_reset_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("lab_cloth_hue_value").assertTextEquals("0°")
    composeTestRule.onNodeWithTag("lab_cloth_patina_value").assertTextEquals("100%")
    composeTestRule.onNodeWithTag("lab_material_reset_button").assertIsNotEnabled()
    assertEquals("Resetting material must not reset camera yaw", orbitYaw, cameraState.yawDeg, 0.01f)

    // Verify no DB records were created
    assertEquals(0, runBlocking { libraryRepo.observeAllBooks().first().size })

    baseBitmap.recycle()
    modifiedBitmap.recycle()
  }
  // --- Rotation refinement stages 1-2: frame-synchronized accumulation ---

  @Test
  fun accumulatedOrbitDeltasInOneFrameMatchImmediateApplication() {
    val deltas =
      listOf(
        Offset(-30f, 5f),
        Offset(-45f, -8f),
        Offset(12f, 20f),
        Offset(-60f, 0f),
        Offset(3f, -14f),
        Offset(-22f, 9f),
      )
    val immediate = BookStage3dLabCameraState()
    deltas.forEach { immediate.applyOrbitDrag(deltaPx = it, density = 2.625f) }

    val accumulated = BookStage3dLabCameraState()
    deltas.forEach { accumulated.enqueueOrbitDrag(deltaPx = it, density = 2.625f) }
    // Nothing moves until the frame flush runs.
    assertEquals(BookStage3dLabCameraState.DEFAULT_YAW_DEG, accumulated.yawDeg, 0.0001f)
    assertEquals(BookStage3dLabCameraState.DEFAULT_PITCH_DEG, accumulated.pitchDeg, 0.0001f)
    assertTrue(accumulated.hasPendingCameraUpdates)
    assertTrue(accumulated.flushPendingCameraUpdates())
    assertFalse(accumulated.hasPendingCameraUpdates)
    // A second flush with nothing pending is a no-op (idle frame costs nothing).
    assertFalse(accumulated.flushPendingCameraUpdates())

    assertEquals(immediate.yawDeg, accumulated.yawDeg, 0.001f)
    assertEquals(immediate.pitchDeg, accumulated.pitchDeg, 0.001f)
    assertEquals(immediate.zoom, accumulated.zoom, 0.0001f)
  }

  @Test
  fun accumulatedPinchAndOrbitKeepExactOrderAndResult() {
    val viewport = IntSize(1080, 2400)
    fun drive(state: BookStage3dLabCameraState, enqueue: Boolean) {
      fun orbit(d: Offset) =
        if (enqueue) state.enqueueOrbitDrag(d, 2.625f) else state.applyOrbitDrag(d, 2.625f)
      fun pinch(z: Float, pan: Offset, c: Offset) =
        if (enqueue) state.enqueuePinchPan(z, pan, c, viewport)
        else state.applyPinchPan(z, pan, c, viewport)
      orbit(Offset(-40f, 10f))
      pinch(1.20f, Offset(15f, -20f), Offset(600f, 1100f))
      // Orbit after pinch must see the new zoom damping, exactly like immediate use.
      orbit(Offset(-40f, 10f))
      pinch(0.85f, Offset(-30f, 25f), Offset(500f, 1200f))
      orbit(Offset(25f, -35f))
    }
    val immediate = BookStage3dLabCameraState().also { drive(it, enqueue = false) }
    val accumulated = BookStage3dLabCameraState().also { drive(it, enqueue = true) }
    assertTrue(accumulated.flushPendingCameraUpdates())

    assertEquals(immediate.yawDeg, accumulated.yawDeg, 0.001f)
    assertEquals(immediate.pitchDeg, accumulated.pitchDeg, 0.001f)
    assertEquals(immediate.zoom, accumulated.zoom, 0.0001f)
    assertEquals(immediate.panX, accumulated.panX, 0.01f)
    assertEquals(immediate.panY, accumulated.panY, 0.01f)
  }

  @Test
  fun accumulatedRotationCrosses359ToZeroContinuously() {
    val state = BookStage3dLabCameraState(initialYawDeg = 359f, initialPitchDeg = 15f)
    // At density 1, -2.78px of drag is about +2 degrees of yaw: 359 -> ~1.
    state.enqueueOrbitDrag(deltaPx = Offset(-1.39f, 0f), density = 1f)
    state.enqueueOrbitDrag(deltaPx = Offset(-1.39f, 0f), density = 1f)
    assertTrue(state.flushPendingCameraUpdates())
    assertEquals(1f, state.yawDeg, 0.05f)
    assertTrue(state.yawDeg in 0f..<360f)

    // And backwards across zero without a discontinuity or clamp.
    val backwards = BookStage3dLabCameraState(initialYawDeg = 1f, initialPitchDeg = 15f)
    backwards.enqueueOrbitDrag(deltaPx = Offset(1.39f, 0f), density = 1f)
    backwards.enqueueOrbitDrag(deltaPx = Offset(1.39f, 0f), density = 1f)
    assertTrue(backwards.flushPendingCameraUpdates())
    assertEquals(359f, backwards.yawDeg, 0.05f)
  }

  @Test
  fun sameDragSlicedAtDifferentFrameRatesLosesNoDelta() {
    // Same total drag (one second of movement) delivered as 60, 90, 120 or an
    // irregular burst of events, each batch flushed once per simulated frame.
    val totalDelta = Offset(-420f, 90f)
    fun runSliced(eventCount: Int, flushEvery: Int): BookStage3dLabCameraState {
      val state = BookStage3dLabCameraState()
      val step = Offset(totalDelta.x / eventCount, totalDelta.y / eventCount)
      repeat(eventCount) { i ->
        state.enqueueOrbitDrag(deltaPx = step, density = 2.625f)
        if ((i + 1) % flushEvery == 0) state.flushPendingCameraUpdates()
      }
      state.flushPendingCameraUpdates()
      return state
    }
    val reference = BookStage3dLabCameraState().also {
      it.applyOrbitDrag(deltaPx = totalDelta, density = 2.625f)
    }
    // 60Hz: 60 events flushed per frame-batch of 1; 120Hz input into 60Hz frames:
    // 120 events flushed every 2; irregular bursts flushed every 7.
    listOf(60 to 1, 90 to 1, 120 to 2, 240 to 4, 97 to 7).forEach { (events, flushEvery) ->
      val sliced = runSliced(events, flushEvery)
      assertEquals(
        "yaw must not depend on event slicing ($events events)",
        reference.yawDeg,
        sliced.yawDeg,
        0.01f,
      )
      assertEquals(
        "pitch must not depend on event slicing ($events events)",
        reference.pitchDeg,
        sliced.pitchDeg,
        0.01f,
      )
    }
  }

  @Test
  fun poseReadsReuseCachedInstanceUntilCameraMoves() {
    val state = BookStage3dLabCameraState()
    val first = state.pose
    assertTrue(first === state.pose)
    state.enqueueOrbitDrag(deltaPx = Offset(-10f, 0f), density = 1f)
    // Still the same pose until the frame flush applies the delta.
    assertTrue(first === state.pose)
    assertTrue(state.flushPendingCameraUpdates())
    val moved = state.pose
    assertFalse(first === moved)
    assertTrue(moved === state.pose)
    assertEquals(state.yawDeg, moved.yawDeg, 0.0001f)
    assertEquals(state.pitchDeg, moved.pitchDeg, 0.0001f)
  }

  @Test
  fun resetDiscardsPendingDeltasInsteadOfLandingThemAfter() {
    val state = BookStage3dLabCameraState()
    state.enqueueOrbitDrag(deltaPx = Offset(-200f, 50f), density = 1f)
    state.snapReset()
    assertFalse(state.hasPendingCameraUpdates)
    assertFalse(state.flushPendingCameraUpdates())
    assertEquals(BookStage3dLabCameraState.DEFAULT_YAW_DEG, state.yawDeg, 0.0001f)
    assertEquals(BookStage3dLabCameraState.DEFAULT_PITCH_DEG, state.pitchDeg, 0.0001f)
  }
}
