package com.soundly.ai.director;

import com.google.mlkit.genai.texttospeech.VoiceInfo;

import java.util.Locale;

/**
 * Una voz cualquiera por la que preguntar cuando la lista llega vacía: {@code checkStatus} es lo único que dice
 * por qué, y pide una voz. En Kotlin el constructor de {@link VoiceInfo} es interno, por eso esto está en Java.
 */
final class AnyVoice {
    private AnyVoice() {
    }

    static VoiceInfo of(Locale locale) {
        // "star02" es una de las que documenta Google.
        return new VoiceInfo("star02", locale, VoiceInfo.Gender.FEMALE, "");
    }
}
