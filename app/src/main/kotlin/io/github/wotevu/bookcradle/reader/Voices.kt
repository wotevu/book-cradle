package io.github.wotevu.bookcradle.reader

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.reader.menu.SpokenVoice
import io.github.wotevu.bookcradle.reader.menu.voiceList
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.ui.Screen
import java.util.Locale

/** The voices and engines on this phone. */
fun Screen.voicePanel() {
    val s = Speaker.service
    if (s != null) {
        show(s.engines(), s.voices())
        return
    }
    // No engine is loaded yet: start one just to get the list.
    var t: TextToSpeech? = null
    t =
        TextToSpeech(
            this,
            { code ->
                runOnUiThread {
                    if (code == 0)
                        show(
                            t!!.engines.map { it.name to it.label },
                            try {
                                t!!.voices?.toList()
                            } catch (_: RuntimeException) {
                                null
                            } ?: emptyList(),
                        )
                    else toast(say(Res.string.voice_none))
                    t?.shutdown()
                }
            },
            S.engine().ifEmpty { null },
        )
}

private fun Screen.show(engines: List<Pair<String, String>>, all: List<Voice>) {
    val mine = Locale.getDefault().language
    val voices =
        all.filter { !it.features.contains("notInstalled") }
            .sortedWith(
                compareBy(
                    { it.locale.language != "en" && it.locale.language != mine },
                    { it.locale.displayName },
                    { it.name },
                )
            )
            .take(150)
            .map { SpokenVoice(it.name, it.locale.displayName, it.isNetworkConnectionRequired) }
    voiceList(engines, voices) {
        try {
            startActivity(Intent("com.android.settings.TTS_SETTINGS"))
        } catch (_: ActivityNotFoundException) {
            toast(say(Res.string.voice_phone_none))
        }
    }
}
