package pl.przepisy.app

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

@Stable
class KitchenTimerState {
    var expanded by mutableStateOf(false)
    var minutes by mutableStateOf("5")
    var seconds by mutableStateOf("00")
    var deadline by mutableLongStateOf(0L)
    var secondsLeft by mutableLongStateOf(0L)
        private set
    var ringing by mutableStateOf(false)
        private set

    val active: Boolean get() = deadline > 0L
    val validDuration: Boolean get() =
        (minutes.toIntOrNull() ?: 0) in 0..999 &&
        (seconds.toIntOrNull() ?: 0) in 0..59 &&
        durationSeconds() > 0

    private fun durationSeconds() = (minutes.toLongOrNull() ?: 0L) * 60L + (seconds.toLongOrNull() ?: 0L)

    fun start() {
        if (!validDuration || active || ringing) return
        secondsLeft = durationSeconds()
        deadline = SystemClock.elapsedRealtime() + secondsLeft * 1000L
    }

    fun stop() {
        deadline = 0L
        secondsLeft = 0L
        ringing = false
    }

    fun refresh() {
        if (deadline == 0L) return
        val msLeft = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        secondsLeft = (msLeft + 999L) / 1000L
        if (msLeft == 0L) {
            deadline = 0L
            ringing = true
        }
    }

    fun formatted(): String = String.format(Locale.ROOT, "%02d:%02d", secondsLeft / 60L, secondsLeft % 60L)

    companion object {
        val Saver = listSaver<KitchenTimerState, Any>(
            save = { listOf(it.expanded, it.minutes, it.seconds, it.deadline, it.ringing) },
            restore = { saved ->
                KitchenTimerState().apply {
                    expanded = saved[0] as Boolean
                    minutes = saved[1] as String
                    seconds = saved[2] as String
                    deadline = saved[3] as Long
                    ringing = saved[4] as Boolean
                    refresh()
                }
            }
        )
    }
}

@Composable
fun rememberKitchenTimer(): KitchenTimerState {
    val timer = rememberSaveable(saver = KitchenTimerState.Saver) { KitchenTimerState() }
    val context = LocalContext.current
    LaunchedEffect(timer.deadline) {
        while (timer.active) {
            timer.refresh()
            if (timer.active) delay(100)
        }
    }
    DisposableEffect(timer.ringing) {
        var player: MediaPlayer? = null
        if (timer.ringing) {
            runCatching {
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                player = MediaPlayer.create(context, R.raw.kitchen_bell, attributes, 0)
                player?.isLooping = true
                player?.start()
            }
        }
        onDispose {
            runCatching { player?.release() }
        }
    }
    return timer
}

@Composable
fun KitchenTimerControls(timer: KitchenTimerState, showToggle: Boolean = true, framed: Boolean = true) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (timer.expanded) {
            if (framed) Card(Modifier.fillMaxWidth()) { TimerInput(timer) }
            else TimerInput(timer)
        }
        if (showToggle) TextButton(onClick = { timer.expanded = !timer.expanded }) {
            Icon(Icons.Default.Timer, "Minutnik", modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (timer.active) timer.formatted() else if (timer.ringing) "00:00" else "Minutnik", fontSize = 12.sp)
        }
    }
}

@Composable
private fun TimerInput(timer: KitchenTimerState) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (timer.active || timer.ringing) {
            Text(timer.formatted(), fontSize = 26.sp, color = MaterialTheme.colorScheme.primary)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = timer.minutes,
                    onValueChange = { timer.minutes = it.filter(Char::isDigit).take(3) },
                    modifier = Modifier.weight(1f), label = { Text("Minuty") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(value = timer.seconds,
                    onValueChange = { timer.seconds = it.filter(Char::isDigit).take(2) },
                    modifier = Modifier.weight(1f), label = { Text("Sekundy") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = (timer.seconds.toIntOrNull() ?: 0) > 59)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { timer.start() }, enabled = timer.validDuration && !timer.active && !timer.ringing,
                modifier = Modifier.weight(1f)) { Text("Start") }
            OutlinedButton(onClick = { timer.stop() }, enabled = timer.active || timer.ringing,
                modifier = Modifier.weight(1f)) { Text("Stop") }
        }
    }
}

@Composable
fun KitchenTimerAlarmDialog(timer: KitchenTimerState) {
    if (timer.ringing) {
        AlertDialog(onDismissRequest = { timer.stop() },
            title = { Text("Czas minął!") },
            text = { Text("Minutnik zakończył odliczanie.") },
            confirmButton = { Button(onClick = { timer.stop() }) { Text("Stop") } })
    }
}
