package com.damonjess.doomsdayassistant

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

class AutomationDiagnosticsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF0B0F0D.toInt()
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        setContent {
            DiagnosticsTheme {
                DiagnosticsScreen()
            }
        }
    }
}

private val DiagGold = Color(0xFFE8A33D)
private val DiagGreen = Color(0xFF8FCB6B)
private val DiagRed = Color(0xFFE06A5F)
private val DiagBlue = Color(0xFF6FB3D9)

@Composable
private fun DiagnosticsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = DiagGold,
            onPrimary = Color(0xFF1B1409),
            secondary = DiagGreen,
            background = Color(0xFF0B0F0D),
            onBackground = Color(0xFFE7EEE6),
            surface = Color(0xFF131B16),
            onSurface = Color(0xFFE7EEE6),
            surfaceVariant = Color(0xFF1B2720),
            onSurfaceVariant = Color(0xFF93A396),
            error = DiagRed,
            outline = Color(0xFF2D3B31)
        ),
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiagnosticsScreen() {
    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(AutomationDiagnostics.snapshot()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(500L)
            snapshot = AutomationDiagnostics.snapshot()
            now = System.currentTimeMillis()
        }
    }

    val accessibilityEnabled = ArenaAutoSelectService.isEnabled(context)
    val accessibilityRunning = ArenaAutoSelectService.isRunning()
    val captureReady = ScreenCaptureState.mediaProjection != null
    val autoPlaying = ScreenCaptureService.isAutoPlaying()

    val startTestOcr: () -> Unit = {
        if (!captureReady) {
            Toast.makeText(
                context,
                "Start the assistant (screen capture) before Test OCR",
                Toast.LENGTH_LONG
            ).show()
        } else {
            try {
                val intent = Intent(context, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_TEST_OCR
                }
                ContextCompat.startForegroundService(context, intent)
                Toast.makeText(
                    context,
                    "Capturing one frame — nothing will be tapped",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (error: Exception) {
                Toast.makeText(
                    context,
                    "Could not start Test OCR: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val startTapTest: () -> Unit = {
        when {
            !captureReady -> Toast.makeText(
                context,
                "Start the assistant (screen capture) before the tap test",
                Toast.LENGTH_LONG
            ).show()
            !accessibilityRunning -> Toast.makeText(
                context,
                "Enable and connect the accessibility service before the tap test",
                Toast.LENGTH_LONG
            ).show()
            else -> try {
                val intent = Intent(context, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_TAP_ALIGNMENT_TEST
                }
                ContextCompat.startForegroundService(context, intent)
                Toast.makeText(
                    context,
                    "Watch for the magenta ring — it will be tapped",
                    Toast.LENGTH_SHORT
                ).show()
            } catch (error: Exception) {
                Toast.makeText(
                    context,
                    "Could not start the tap test: ${error.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Automation diagnostics", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(
                        onClick = { (context as? android.app.Activity)?.finish() }
                    ) { Text("←", fontSize = 22.sp) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Live values from capture → OCR → planner → gesture. Nothing on this screen taps the game.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            DiagCard("Status") {
                StatusLine(
                    "Accessibility service",
                    when {
                        !accessibilityEnabled -> "Not enabled"
                        accessibilityRunning -> "Enabled and connected"
                        else -> "Enabled but not connected — toggle it"
                    },
                    when {
                        !accessibilityEnabled -> DiagRed
                        accessibilityRunning -> DiagGreen
                        else -> DiagGold
                    }
                )
                StatusLine(
                    "Screen capture session",
                    if (captureReady) "Ready" else "Not ready — Start Assistant",
                    if (captureReady) DiagGreen else DiagRed
                )
                StatusLine(
                    "Auto-Play",
                    if (autoPlaying) "Running" else "Stopped",
                    if (autoPlaying) DiagGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Logcat: adb logcat -s DoomsdayCapture",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            DiagCard("Test OCR (no taps)") {
                Button(onClick = startTestOcr) {
                    Text("Capture one frame and list OCR tokens", fontSize = 12.sp)
                }
                Text(
                    "The capture reads whatever is currently on screen. For a game frame, use the floating button's 🧪 Test OCR while the game is visible, then return here. Auto-Play and Collect must be stopped first.",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            DiagCard("Last captured frame") {
                val capture = snapshot.capture
                if (capture == null) {
                    Text("No frame captured yet.", fontSize = 11.sp)
                } else {
                    StatusLine("Dimensions", "${capture.width} x ${capture.height}")
                    StatusLine(
                        "Non-black pixels",
                        "${capture.nonBlackPercent}%",
                        if (capture.blank) DiagRed else DiagGreen
                    )
                    StatusLine(
                        "Blank / black frame",
                        if (capture.blank) "YES — capture is probably broken" else "no",
                        if (capture.blank) DiagRed else DiagGreen
                    )
                    StatusLine(
                        "Fresh after last tap",
                        if (capture.fresh) "yes" else "no — frame predates the last tap",
                        if (capture.fresh) DiagGreen else DiagGold
                    )
                    StatusLine(
                        "Frame age",
                        if (capture.frameAgeMs < 0) "unknown" else "${capture.frameAgeMs} ms",
                        if (capture.frameAgeMs < 0 || capture.frameAgeMs <= 900) DiagGreen else DiagGold
                    )
                    Text("at ${stamp(capture.at)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!capture.fresh) {
                        Text(
                            "No frame was produced after the last tap within 700 ms, so the newest buffered frame was used. Auto-Play may be reading the screen it just left; check that the game is still redrawing and the capture session is alive.",
                            fontSize = 10.sp,
                            color = DiagGold
                        )
                    }
                }
                val error = snapshot.captureError
                if (error != null) {
                    Text(
                        "Capture error: $error (${stamp(snapshot.captureErrorAt)})",
                        fontSize = 11.sp,
                        color = DiagRed
                    )
                }
            }

            DiagCard("Capture ↔ display alignment") {
                val alignment = snapshot.alignment
                if (alignment == null) {
                    Text("No frame sampled yet.", fontSize = 11.sp)
                } else {
                    StatusLine("Captured frame", "${alignment.captureWidth} x ${alignment.captureHeight}")
                    StatusLine("Display", "${alignment.displayWidth} x ${alignment.displayHeight}")
                    StatusLine("Rotation", ScreenGeometry.rotationLabel(alignment.rotation))
                    StatusLine(
                        "Capture ↔ display",
                        when {
                            alignment.aligned -> "aligned"
                            alignment.swapped -> "rotated mismatch"
                            else -> "size mismatch"
                        },
                        if (alignment.aligned) DiagGreen else DiagRed
                    )
                    Text(
                        alignment.summary,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(onClick = startTapTest) {
                    Text("Run tap alignment test", fontSize = 12.sp)
                }
                Text(
                    "Draws a magenta ring, taps it through the accessibility service, then checks both the touch and the captured frame. The ring catches the tap, so the game is not touched. Stop Auto-Play and Collect first.",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val tapTest = snapshot.tapTest
                if (tapTest == null) {
                    Text("No tap test yet.", fontSize = 11.sp)
                } else {
                    StatusLine(
                        "Tap test",
                        if (tapTest.passed) "PASS" else "FAIL",
                        if (tapTest.passed) DiagGreen else DiagRed
                    )
                    if (!tapTest.targetX.isNaN()) {
                        StatusLine(
                            "Target",
                            "(${tapTest.targetX.roundToInt()}, ${tapTest.targetY.roundToInt()})"
                        )
                    }
                    if (!tapTest.touchX.isNaN()) {
                        StatusLine(
                            "Tap landed",
                            "(${tapTest.touchX.roundToInt()}, ${tapTest.touchY.roundToInt()}) " +
                                "Δ ${hypot(tapTest.touchX - tapTest.targetX, tapTest.touchY - tapTest.targetY).roundToInt()} px"
                        )
                    } else {
                        Text(
                            "The accessibility tap never reached the ring.",
                            fontSize = 11.sp,
                            color = DiagRed
                        )
                    }
                    if (!tapTest.ringX.isNaN()) {
                        StatusLine(
                            "Ring in frame",
                            "(${tapTest.ringX.roundToInt()}, ${tapTest.ringY.roundToInt()}) " +
                                "Δ ${hypot(tapTest.ringX - tapTest.targetX, tapTest.ringY - tapTest.targetY).roundToInt()} px"
                        )
                    } else {
                        Text(
                            "The magenta ring was not found in the captured frame.",
                            fontSize = 11.sp,
                            color = DiagRed
                        )
                    }
                    if (tapTest.tolerancePx > 0f) {
                        StatusLine("Tolerance", "${tapTest.tolerancePx.roundToInt()} px")
                    }
                    Text(
                        tapTest.note,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "at ${stamp(tapTest.at)}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            DiagCard("Last automation OCR") {
                val ocr = snapshot.ocr
                if (ocr == null) {
                    Text("No Auto-Play / Collect OCR yet.", fontSize = 11.sp)
                } else {
                    OcrDetails(ocr)
                }
            }

            DiagCard("Last Test OCR") {
                val test = snapshot.testOcr
                if (test == null) {
                    Text("No Test OCR run yet.", fontSize = 11.sp)
                } else {
                    OcrDetails(test)
                }
            }

            DiagCard("Last planner decision") {
                val planner = snapshot.planner
                if (planner == null) {
                    Text("No planner run yet.", fontSize = 11.sp)
                } else {
                    StatusLine(
                        "Reason",
                        planner.reason,
                        when (planner.reason) {
                            "SELECTED", "TARGETS" -> DiagGreen
                            "BLOCKED" -> DiagRed
                            else -> DiagGold
                        }
                    )
                    StatusLine("Source", planner.source)
                    StatusLine("OCR tokens", planner.tokenCount.toString())
                    Text(planner.detail, fontSize = 11.sp)
                    Text("at ${stamp(planner.at)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            DiagCard("Profile-page guard") {
                val guard = snapshot.guard
                if (guard == null) {
                    Text("No Auto-Play step has evaluated the guard yet.", fontSize = 11.sp)
                } else {
                    StatusLine(
                        "${guard.source} guard",
                        if (guard.evidence == null) "allowed" else "stopped",
                        if (guard.evidence == null) DiagGreen else DiagGold
                    )
                    if (guard.evidence != null) {
                        Text(
                            "Matched \"${guard.evidence}\" — read-only hero/beast page.",
                            fontSize = 11.sp
                        )
                    } else {
                        Text(
                            "No hero/beast landmark in ${guard.tokenCount} OCR token(s). Generic Might / Squad / Level text no longer stops Auto-Play.",
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        "at ${stamp(guard.at)}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            DiagCard("Last gesture") {
                val gesture = snapshot.gesture
                if (gesture == null) {
                    Text("No tap attempted yet.", fontSize = 11.sp)
                } else {
                    StatusLine(
                        "Accessibility tap",
                        if (gesture.accepted) "accepted" else "returned false",
                        if (gesture.accepted) DiagGreen else DiagRed
                    )
                    Text(gesture.target, fontSize = 11.sp)
                    Text("at ${stamp(gesture.at)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            DiagCard("Last stop reason") {
                val stop = snapshot.stop
                if (stop == null) {
                    Text("Nothing stopped yet.", fontSize = 11.sp)
                } else {
                    Text(stop.reason, fontSize = 12.sp, color = DiagGold)
                    Text("at ${stamp(stop.at)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val state = snapshot.state
                if (state != null) {
                    Text(
                        "Last state: ${state.state} (${stamp(state.at)})",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Updated ${((now - state.at) / 1000L).coerceAtLeast(0)}s ago",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        "No automation state recorded yet.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DiagCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, fontSize = 11.sp, color = color)
    }
}

@Composable
private fun OcrDetails(info: AutomationDiagnostics.OcrInfo) {
    StatusLine("Tokens", info.tokens.size.toString())
    StatusLine("Elapsed", "${info.millis} ms")
    if (info.timedOut) {
        Text("TIMED OUT after 6 seconds", fontSize = 11.sp, color = DiagRed)
    }
    info.error?.let { Text("Error: $it", fontSize = 11.sp, color = DiagRed) }
    Text("at ${stamp(info.at)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (info.tokens.isEmpty()) {
        Text(
            "OCR returned no text. Check the captured frame above: if it is blank/black, MediaProjection is the problem.",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        info.tokens.take(100).forEach { token ->
            Text(
                "\"${token.text.replace("\n", "\\n")}\"  " +
                    "[${token.left},${token.top} → ${token.right},${token.bottom}]  " +
                    "${token.right - token.left}x${token.bottom - token.top}px",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (info.tokens.size > 100) {
            Text("Showing first 100 of ${info.tokens.size} tokens.", fontSize = 10.sp)
        }
    }
}

private fun stamp(value: Long): String {
    if (value <= 0L) return "never"
    return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(value))
}
