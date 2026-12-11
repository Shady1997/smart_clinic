package com.smartclinic.voice;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Speech-to-text for the voice assistant, from .env. Uses the open-source Whisper ASR web service
 * (github.com/ahmetoner/whisper-asr-webservice, MIT) running in Docker on your own server: audio never leaves it.
 */
@ConfigurationProperties(prefix = "app.voice")
public record VoiceProperties(boolean enabled, String sttUrl) {
    public boolean on() { return enabled && sttUrl != null && !sttUrl.isBlank(); }
}
