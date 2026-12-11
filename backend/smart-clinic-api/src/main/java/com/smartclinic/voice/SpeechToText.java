package com.smartclinic.voice;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/** Sends a short recording to the local Whisper service and returns the text. */
@Component
public class SpeechToText {
    private static final Logger log = LoggerFactory.getLogger(SpeechToText.class);
    private final VoiceProperties props;
    private final RestClient http;

    public SpeechToText(VoiceProperties props) {
        this.props = props;
        var f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(5));
        f.setReadTimeout(Duration.ofSeconds(120)); // CPU transcription of a 1-minute clip can take a while
        this.http = RestClient.builder().requestFactory(f).build();
    }

    public boolean available() { return props.on(); }

    public String transcribe(byte[] audio, String filename, String language) {
        if (!props.on()) throw new BusinessException(ErrorCode.VOICE_UNAVAILABLE, "Voice typing isn't set up on this server. Type your instruction instead.");
        var form = new LinkedMultiValueMap<String, Object>();
        form.add("audio_file", new ByteArrayResource(audio) {
            @Override public String getFilename() { return filename == null ? "voice.webm" : filename; }
        });
        String lang = "en".equals(language) ? "en" : "ar";
        try {
            String text = http.post()
                    .uri(props.sttUrl().replaceAll("/+$", "") + "/asr?encode=true&task=transcribe&output=txt&language=" + lang)
                    .contentType(MediaType.MULTIPART_FORM_DATA).body(form).retrieve().body(String.class);
            return text == null ? "" : text.strip();
        } catch (RuntimeException e) {
            log.warn("Speech-to-text failed: {}", e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.VOICE_UNAVAILABLE, "Voice typing isn't available right now. Type your instruction instead.");
        }
    }
}
