package com.dark.darknama.ui.theme

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.SystemClock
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LiqueedBackdropPipelineTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var backdropOrigin = Offset.Zero
    private var surfaceOrigin = Offset.Zero
    private var surfaceSize = Size.Zero

    @Test
    fun connectedCapsuleReplaysBackdropAndRefractsItsPerimeter() {
        compose.setContent {
            LiqueedBackdropHost(
                enabled = true,
                modifier = Modifier.fillMaxSize().onGloballyPositioned {
                    backdropOrigin = it.positionInWindow()
                },
                background = {
                    Canvas(Modifier.fillMaxSize()) {
                        var y = 0
                        while (y < size.height) {
                            var x = 0
                            while (x < size.width) {
                                drawRect(
                                    color = Color(
                                        red = ((x / 8) % 256) / 255f,
                                        green = ((y / 8) % 256) / 255f,
                                        blue = 64 / 255f,
                                    ),
                                    topLeft = Offset(x.toFloat(), y.toFloat()),
                                    size = Size(8f, 8f),
                                )
                                x += 8
                            }
                            y += 8
                        }
                    }
                },
                content = {
                    // Hide the visible source. The capsule can only show pixels replayed from
                    // the captured backdrop GraphicsLayer.
                    Box(Modifier.fillMaxSize().background(Color.Black))
                    Box(
                        Modifier.offset { IntOffset(120, 420) }
                            .size(240.dp, 120.dp)
                            .onGloballyPositioned {
                                surfaceOrigin = it.positionInWindow()
                                surfaceSize = Size(it.size.width.toFloat(), it.size.height.toFloat())
                            }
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
        SystemClock.sleep(350)
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        try {
            val location = IntArray(2)
            compose.activity.window.decorView.getLocationOnScreen(location)

            fun sample(fx: Float, fy: Float): Pair<Int, Offset> {
                val point = surfaceOrigin + Offset(surfaceSize.width * fx, surfaceSize.height * fy)
                val pixel = screenshot.getPixel(
                    point.x.toInt() + location[0],
                    point.y.toInt() + location[1],
                )
                return pixel to (point - backdropOrigin)
            }

            val (centre, centreAt) = sample(0.5f, 0.5f)
            val expectedRed = (centreAt.x.toInt() / 8) % 256
            val expectedGreen = (centreAt.y.toInt() / 8) % 256
            assertTrue(
                "Capsule centre must contain captured backdrop pixels, got " +
                    "rgb(${AndroidColor.red(centre)}, ${AndroidColor.green(centre)}, ${AndroidColor.blue(centre)})",
                AndroidColor.blue(centre) in 35..95 &&
                    abs(AndroidColor.red(centre) - expectedRed) < 35 &&
                    abs(AndroidColor.green(centre) - expectedGreen) < 35,
            )

            val (rim, rimAt) = sample(0.5f, 0.025f)
            val expectedRimGreen = (rimAt.y.toInt() / 8) % 256
            val actualRimGreen = AndroidColor.green(rim)
            val shift = (expectedRimGreen - actualRimGreen + 256) % 256
            assertTrue(
                "Capsule's top perimeter must refract pixels from outside its silhouette; " +
                    "expected row $expectedRimGreen, got $actualRimGreen",
                shift >= 1,
            )
        } finally {
            screenshot.recycle()
        }
    }
}
