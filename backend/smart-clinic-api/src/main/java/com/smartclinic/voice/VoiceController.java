package com.smartclinic.voice;

import com.smartclinic.authorization.RequiresTenant;
import com.smartclinic.authorization.TenantContexts;
import com.smartclinic.common.api.ApiResponse;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

/**
 * Voice assistant for clinic setup: turn speech into text (own Whisper server) and text into proposed changes.
 * Nothing is changed here; the app applies the changes the doctor confirms through the normal APIs and permissions.
 */
@RestController
@RequestMapping("/api/v1/voice")
public class VoiceController {
    public record InterpretRequest(String text) {}
    public record Interpretation(String text, List<VoiceCommand> commands, List<String> notUnderstood) {}

    static final long MAX_AUDIO = 10L * 1024 * 1024;
    private final SpeechToText stt;
    private final ClinicRepository clinics;

    public VoiceController(SpeechToText stt, ClinicRepository clinics) {
        this.stt = stt;
        this.clinics = clinics;
    }

    @GetMapping("/status")
    @RequiresTenant(clinic = true)
    public ApiResponse<Map<String, Boolean>> status() {
        return ApiResponse.ok(Map.of("speechToText", stt.available()));
    }

    @PostMapping(value = "/transcribe", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequiresTenant(clinic = true)
    public ApiResponse<Interpretation> transcribe(@RequestPart("audio") MultipartFile audio,
                                                  @RequestParam(defaultValue = "ar") String language) throws IOException {
        if (audio.isEmpty()) throw new BusinessException(ErrorCode.FILE_EMPTY, "Nothing was recorded. Try again.");
        if (audio.getSize() > MAX_AUDIO) throw new BusinessException(ErrorCode.FILE_TOO_LARGE, "The recording is too long. Keep it under a minute.");
        String text = stt.transcribe(audio.getBytes(), audio.getOriginalFilename(), language);
        return ApiResponse.ok(interpret(text));
    }

    @PostMapping("/interpret")
    @RequiresTenant(clinic = true)
    public ApiResponse<Interpretation> interpretText(@RequestBody InterpretRequest r) {
        String text = r.text() == null ? "" : r.text();
        if (text.length() > 2000) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "Some text is too long. Shorten it and try again.");
        return ApiResponse.ok(interpret(text));
    }

    private Interpretation interpret(String text) {
        var ctx = TenantContexts.requireClinic();
        String tz = clinics.findById(ctx.clinicId()).map(c -> c.getTimezone()).orElse("Africa/Cairo");
        LocalDate today;
        try {
            today = LocalDate.now(ZoneId.of(tz));
        } catch (java.time.DateTimeException e) {
            today = LocalDate.now(ZoneId.of("Africa/Cairo"));
        }
        var r = VoiceCommandParser.parse(text, today);
        return new Interpretation(text, r.commands(), r.notUnderstood());
    }
}
