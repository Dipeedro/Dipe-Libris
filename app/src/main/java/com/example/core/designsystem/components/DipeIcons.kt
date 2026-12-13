package com.example.core.designsystem.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom editorial vector icons built on the exact 24dp Material icon grid and
 * 1.9dp stroke geometry so all navigation tabs share one consistent visual weight.
 */
object DipeIcons {

  val BookshelfOutlined: ImageVector by lazy {
    ImageVector.Builder(
        name = "BookshelfOutlined",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        // Left tall upright book spine (outer bounds 3.2..7.8, 4.0..20.0 match BookshelfFilled)
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 1.6f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          moveTo(4.0f, 4.8f)
          lineTo(7.0f, 4.8f)
          lineTo(7.0f, 19.2f)
          lineTo(4.0f, 19.2f)
          close()
          moveTo(4.0f, 8.0f)
          lineTo(7.0f, 8.0f)
        }
        // Center medium upright book spine (outer bounds 9.2..13.8, 6.0..20.0 match BookshelfFilled)
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 1.6f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          moveTo(10.0f, 6.8f)
          lineTo(13.0f, 6.8f)
          lineTo(13.0f, 19.2f)
          lineTo(10.0f, 19.2f)
          close()
          moveTo(10.0f, 16.4f)
          lineTo(13.0f, 16.4f)
        }
        // Right leaning book resting on the shelf (harmonized inside BookshelfFilled bounds)
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 1.6f,
          strokeLineCap = StrokeCap.Round,
          strokeLineJoin = StrokeJoin.Round,
        ) {
          moveTo(15.8f, 6.0f)
          lineTo(18.6f, 5.4f)
          lineTo(20.9f, 18.4f)
          lineTo(18.1f, 19.0f)
          close()
        }
      }
      .build()
  }

  val BarChartOutlined: ImageVector by lazy {
    ImageVector.Builder(
        name = "BarChartOutlined",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        // Hollow bars whose outer stroke edges (with 1.4f strokeWidth) match Icons.Filled.BarChart:
        // Left: x=4..8, y=9..20 | Middle: x=10..14, y=4..20 | Right: x=16..20, y=13..20
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 1.4f,
          strokeLineCap = StrokeCap.Square,
          strokeLineJoin = StrokeJoin.Miter,
        ) {
          moveTo(4.7f, 9.7f)
          lineTo(7.3f, 9.7f)
          lineTo(7.3f, 19.3f)
          lineTo(4.7f, 19.3f)
          close()

          moveTo(10.7f, 4.7f)
          lineTo(13.3f, 4.7f)
          lineTo(13.3f, 19.3f)
          lineTo(10.7f, 19.3f)
          close()

          moveTo(16.7f, 13.7f)
          lineTo(19.3f, 13.7f)
          lineTo(19.3f, 19.3f)
          lineTo(16.7f, 19.3f)
          close()
        }
      }
      .build()
  }

  val AutoStoriesOutlined: ImageVector by lazy {
    ImageVector.Builder(
        name = "AutoStoriesOutlined",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        // Outer silhouette and bookmark match Icons.Filled.AutoStories bounds (x=1..23, y=1..21.5)
        path(
          fill = SolidColor(Color.Black),
          pathFillType = PathFillType.EvenOdd,
        ) {
          // Bookmark (identical to Filled.AutoStories)
          moveTo(19.0f, 1.0f)
          lineToRelative(-5.0f, 5.0f)
          verticalLineToRelative(11.0f)
          lineToRelative(5.0f, -4.5f)
          lineTo(19.0f, 1.0f)
          close()

          // Book outer rim (right rim + center spine + left page outer contour + bottom rim)
          moveTo(23.0f, 6.0f)
          curveToRelative(-0.6f, -0.45f, -1.25f, -0.75f, -2.0f, -1.0f)
          verticalLineToRelative(13.5f)
          curveToRelative(-1.1f, -0.35f, -2.3f, -0.5f, -3.5f, -0.5f)
          curveToRelative(-1.7f, 0.0f, -4.15f, 0.65f, -5.5f, 1.5f)
          verticalLineTo(6.0f)
          curveToRelative(-1.45f, -1.1f, -3.55f, -1.5f, -5.5f, -1.5f)
          reflectiveCurveTo(2.45f, 4.9f, 1.0f, 6.0f)
          verticalLineToRelative(14.65f)
          curveToRelative(0.0f, 0.25f, 0.25f, 0.5f, 0.5f, 0.5f)
          curveToRelative(0.1f, 0.0f, 0.15f, -0.05f, 0.25f, -0.05f)
          curveTo(3.1f, 20.45f, 5.05f, 20.0f, 6.5f, 20.0f)
          curveToRelative(1.95f, 0.0f, 4.05f, 0.4f, 5.5f, 1.5f)
          curveToRelative(1.35f, -0.85f, 3.8f, -1.5f, 5.5f, -1.5f)
          curveToRelative(1.65f, 0.0f, 3.35f, 0.3f, 4.75f, 1.05f)
          curveToRelative(0.1f, 0.05f, 0.15f, 0.05f, 0.25f, 0.05f)
          curveToRelative(0.25f, 0.0f, 0.5f, -0.25f, 0.5f, -0.5f)
          verticalLineTo(6.0f)
          close()

          // Hollow left page cutout
          moveTo(10.0f, 18.7f)
          curveTo(8.86f, 18.21f, 7.69f, 18.0f, 6.5f, 18.0f)
          curveTo(5.31f, 18.0f, 4.14f, 18.21f, 3.0f, 18.7f)
          verticalLineTo(7.1f)
          curveTo(4.11f, 6.6f, 5.28f, 6.35f, 6.5f, 6.35f)
          curveTo(7.7f, 6.35f, 8.89f, 6.6f, 10.0f, 7.1f)
          verticalLineTo(18.7f)
          close()
        }
      }
      .build()
  }

  val BookshelfFilled: ImageVector by lazy {
    ImageVector.Builder(
        name = "BookshelfFilled",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        // Left spine (solid with crisp negative-space top band)
        path(
          fill = SolidColor(Color.Black),
          pathFillType = PathFillType.EvenOdd,
        ) {
          moveTo(3.2f, 4.0f)
          lineTo(7.8f, 4.0f)
          lineTo(7.8f, 20.0f)
          lineTo(3.2f, 20.0f)
          close()
          moveTo(4.2f, 7.2f)
          lineTo(6.8f, 7.2f)
          lineTo(6.8f, 8.8f)
          lineTo(4.2f, 8.8f)
          close()
        }
        // Center spine (solid with crisp negative-space lower band)
        path(
          fill = SolidColor(Color.Black),
          pathFillType = PathFillType.EvenOdd,
        ) {
          moveTo(9.2f, 6.0f)
          lineTo(13.8f, 6.0f)
          lineTo(13.8f, 20.0f)
          lineTo(9.2f, 20.0f)
          close()
          moveTo(10.2f, 15.6f)
          lineTo(12.8f, 15.6f)
          lineTo(12.8f, 17.2f)
          lineTo(10.2f, 17.2f)
          close()
        }
        // Right leaning spine
        path(
          fill = SolidColor(Color.Black),
        ) {
          moveTo(14.9f, 5.4f)
          lineTo(19.3f, 4.4f)
          lineTo(21.8f, 19.0f)
          lineTo(17.4f, 20.0f)
          close()
        }
      }
      .build()
  }

  val Barcode: ImageVector by lazy {
    ImageVector.Builder(
        name = "Barcode",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .apply {
        path(
          stroke = SolidColor(Color.Black),
          strokeLineWidth = 1.9f,
          strokeLineCap = StrokeCap.Round,
        ) {
          moveTo(3.5f, 6.0f)
          lineTo(3.5f, 18.0f)
          moveTo(7.5f, 6.0f)
          lineTo(7.5f, 15.5f)
          moveTo(11.5f, 6.0f)
          lineTo(11.5f, 18.0f)
          moveTo(15.5f, 6.0f)
          lineTo(15.5f, 15.5f)
          moveTo(20.0f, 6.0f)
          lineTo(20.0f, 18.0f)
        }
      }
      .build()
  }
}
