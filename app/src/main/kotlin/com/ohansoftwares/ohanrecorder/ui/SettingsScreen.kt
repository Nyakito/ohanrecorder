package com.ohansoftwares.ohanrecorder.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohansoftwares.ohanrecorder.AppName
import com.ohansoftwares.ohanrecorder.Live
import com.ohansoftwares.ohanrecorder.core.Quality

private const val WAVE = "M4 12h1.500M7.500 8.500v7M11 5v14M14.500 8v8M18 10.500v3M20 12h0.500"
private const val VOICE = "M12 3.500a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3zM6 11.500a6 6 0 0 0 12 0M12 17.500V20.500"

@Composable
internal fun SettingsScreen(act: Actions, onBack: () -> Unit) {
    val context = LocalContext.current
    val name = remember { NameState(context) }
    var q by remember { mutableStateOf(act.quality()) }
    var clean by remember { mutableStateOf(act.clean()) }

    SettingsPage(onBack, panels = {
        Panel(name.open, onClose = { name.open = false }, title = "App name") {
            NamePanel(name.current) { n -> AppName.choose(context, n); name.current = n; name.open = false; Live.note = "${n.label} when you leave the app" }
        }
    }) {
        Group("General") {
            NameSetting(name.current) { name.open = true }
        }
        Group("Quality") {
            Quality.entries.forEachIndexed { i, option ->
                if (i > 0) Rule()
                Setting(WAVE, option.label, option.detail, onClick = { q = option; act.setQuality(option) }) {
                    if (option == q) Icon(Icons.CHECK, size = 20.dp) else Spacer(Modifier.size(20.dp))
                }
            }
        }
        Group("Sound") {
            SettingSwitch(VOICE, "Clean up voice", "Less background noise and steadier loudness. Best for talks, not music.", clean) { clean = it; act.setClean(it) }
        }
        Say("Quality and clean-up apply to the next recording.", Modifier.padding(start = 6.dp, top = 10.dp), size = 13.sp, color = Faint)
        About("OhanRecorder", "https://github.com/Nyakito/ohanrecorder",
            "No internet, no accounts, no ads. Recordings stay on this phone until you share them.") { Live.note = it }
    }
}
