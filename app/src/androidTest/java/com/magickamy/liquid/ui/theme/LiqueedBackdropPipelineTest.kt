package com.magickamy.liquid.ui.theme

import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiqueedBackdropPipelineTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun connectedCapsuleReplaysBackdropAndRefractsItsPerimeter() {
        compose.setContent {
            LiqueedBackdropHost(
                enabled = true,
                modifier = Modifier.fillMaxSize(),
                background = {
                    Canvas(Modifier.fillMaxSize()) {
                        var y = 0
                        while (y < size.height) {
                            drawRect(
                                color = Color(
                                    red = 0.10f,
                                    green = if ((y / 8) % 2 == 0) 1f else 0f,
                                    blue = 0.25f,
                                ),
                                topLeft = Offset(0f, y.toFloat()),
                                size = Size(size.width, 8f),
                            )
                            y += 8
                        }
                    }
                },
                content = {
                    // Hide the source on screen; the glass must display the recorded layer.
                    Box(Modifier.fillMaxSize().background(Color.Black))
                    Box(
                        Modifier.offset { IntOffset(120, 420) }
                            .size(240.dp, 120.dp)
                            .testTag("liqueed-capsule")
                            .liqueedSurface(
                                shape = Liqueed.CapsuleShape,
                                tokens = Liqueed.Default.copy(
                                    tint = Color.Transparent,
                                    highlight = Color.Transparent,
                                    edge = Color.Transparent,
                                    shadow = Color.Transparent,
                                    surfaceAlpha = 0f,
                                    blurStrength = 0f,
                                    refractionStrength = 1f,
                                    borderWidth = 0.dp,
                                    elevation = 0.dp,
                                ),
                                shadow = false,
                            )
                    )
                },
            )
        }

        compose.waitForIdle()
        val bitmap = compose.onNodeWithTag("liqueed-capsule")
            .captureToImage()
            .asAndroidBitmap()
        try {
            val centre = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            assertTrue(
                "Capsule centre must replay the hidden backdrop; got " +
                    "rgb(${android.graphics.Color.red(centre)}, " +
                    "${android.graphics.Color.green(centre)}, ${android.graphics.Color.blue(centre)})",
                android.graphics.Color.red(centre) in 10..110 &&
                    android.graphics.Color.blue(centre) in 40..120,
            )

            val rim = bitmap.getPixel(bitmap.width / 2, (bitmap.height * 0.025f).toInt())
            assertTrue(
                "Top capsule rim must refract the bright band from outside its silhouette; " +
                    "got green=${android.graphics.Color.green(rim)}",
                android.graphics.Color.green(rim) > 180,
            )
        } finally {
            bitmap.recycle()
        }
    }
}
