package com.gesturebridge.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Screen { Home, Recognize, Teach }

class MainActivity : ComponentActivity() {
    private lateinit var controller: Controller

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = Controller(applicationContext)
        setContent { GestureBridgeTheme { App(controller) } }
    }

    override fun onDestroy() {
        super.onDestroy()
        controller.shutdown()
    }
}

private val Teal = Color(0xFF00897B)

@Composable
fun GestureBridgeTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme())
        darkColorScheme(primary = Color(0xFF26C6DA), onPrimary = Color.Black)
    else lightColorScheme(primary = Teal)
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(c: Controller) {
    var screen by remember { mutableStateOf(Screen.Home) }
    BackHandler(screen != Screen.Home) { screen = Screen.Home }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.systemBarsPadding()) {
            when (screen) {
                Screen.Home -> HomeScreen(c, onStart = { screen = Screen.Recognize }, onTeach = { screen = Screen.Teach })
                Screen.Recognize -> RecognizeScreen(c, onBack = { screen = Screen.Home }, onTeach = { screen = Screen.Teach })
                Screen.Teach -> TeachScreen(c, onBack = { screen = Screen.Home })
            }
        }
    }
}

@Composable
fun HomeScreen(c: Controller, onStart: () -> Unit, onTeach: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(28.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(96.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
            Text("\uD83E\uDD1F", fontSize = 48.sp)
        }
        Spacer(Modifier.height(20.dp))
        Text("GestureBridge", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Your hands speak. Your phone understands.", fontSize = 16.sp, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(20.dp))
        Text(
            "GestureBridge uses your camera and on-device AI to recognise a small set of hand gestures " +
                "and turn them into text and speech. Everything runs offline on your phone.",
            fontSize = 16.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(32.dp))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(60.dp)) {
            Text("Start Recognition", fontSize = 18.sp)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onTeach, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("Teach / manage gestures (${c.gestureCounts.size} saved)", fontSize = 16.sp)
        }
    }
}

@Composable
fun TopRow(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text("← Back", fontSize = 16.sp) }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun RecognizeScreen(c: Controller, onBack: () -> Unit, onTeach: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopRow("Live recognition", onBack)
        CameraGate {
            Column(Modifier.fillMaxSize()) {
                CameraView(c, Modifier.fillMaxWidth().weight(1f))
                Column(Modifier.padding(16.dp)) {
                    val p = c.current
                    val ok = p.label != null && p.confidence >= Controller.CONF_MIN
                    Text(
                        when {
                            c.gestureCounts.isEmpty() -> "No gestures taught yet"
                            !c.handVisible -> "Show your hand"
                            ok -> p.label!!
                            else -> "Not sure…"
                        },
                        fontSize = 32.sp, fontWeight = FontWeight.Bold,
                        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                    LinearProgressIndicator(progress = { if (c.handVisible) p.confidence else 0f }, modifier = Modifier.fillMaxWidth().height(8.dp))
                    Text("Confidence ${(p.confidence * 100).toInt()}%   •   ${c.fps} FPS   •   ${c.latencyMs} ms",
                        fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(10.dp))
                    Card(Modifier.fillMaxWidth().heightIn(min = 72.dp)) {
                        Text(
                            if (c.conversation.isEmpty()) "Recognised words appear here" else c.conversation.joinToString(" "),
                            fontSize = 22.sp, modifier = Modifier.padding(14.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { c.speak() }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Speak", fontSize = 16.sp) }
                        OutlinedButton(onClick = { c.clear() }, modifier = Modifier.weight(1f).height(52.dp)) { Text("Clear", fontSize = 16.sp) }
                    }
                    if (c.gestureCounts.isEmpty()) {
                        TextButton(onClick = onTeach) { Text("Teach your first gesture") }
                    }
                }
            }
        }
    }
}

@Composable
fun TeachScreen(c: Controller, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TopRow("Teach gestures", onBack)
        CameraGate {
            Column(Modifier.fillMaxSize()) {
                CameraView(c, Modifier.fillMaxWidth().weight(1f))
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text("Word for this gesture (e.g. Hello)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    val capturing = c.captureLabel != null
                    Button(
                        onClick = { c.startCapture(name) },
                        enabled = name.isNotBlank() && c.handVisible && !capturing,
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Text(
                            if (capturing) "Capturing ${c.captureProgress}/${Controller.CAPTURE_COUNT} – move hand slightly"
                            else if (!c.handVisible) "Show your hand to capture" else "Capture ${Controller.CAPTURE_COUNT} samples",
                            fontSize = 16.sp
                        )
                    }
                    Text(
                        "Tip: teach only signs confirmed by a knowledgeable ISL user. Use the same camera (front/rear) for teaching and recognising.",
                        fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }
                LazyColumn(Modifier.heightIn(max = 160.dp).padding(horizontal = 16.dp)) {
                    items(c.gestureCounts.entries.toList()) { (label, n) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("$label  ($n samples)", fontSize = 16.sp, modifier = Modifier.weight(1f))
                            TextButton(onClick = { c.deleteGesture(label) }) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }
}
