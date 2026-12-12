package com.smartclinic.common.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ServerMessagesTest {

    @AfterEach
    void clear() { RequestContextHolder.resetRequestAttributes(); }

    private static void language(String header) {
        var req = new MockHttpServletRequest();
        if (header != null) req.addHeader("Accept-Language", header);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    @Test
    void englishStaysEnglish() {
        language("en");
        assertThat(ServerMessages.localize("VALIDATION_FAILED", "Not enough points.", null)).isEqualTo("Not enough points.");
        language(null);
        assertThat(ServerMessages.localize("VALIDATION_FAILED", "Not enough points.", null)).isEqualTo("Not enough points.");
    }

    @Test
    void arabicReaderGetsArabic() {
        language("ar,en;q=0.8");
        assertThat(ServerMessages.localize("VALIDATION_FAILED", "Not enough points.", null)).isEqualTo("النقاط غير كافية.");
        // A value filled in by the server (a weekday) is translated too.
        assertThat(ServerMessages.localize("SCHEDULE_INVALID", "Working blocks on MONDAY overlap.", null)).contains("الاثنين");
        // Codes with a general message, values from details.
        assertThat(ServerMessages.localize("PERMISSION_DENIED", "You do not have permission for this action.", null))
                .doesNotContainPattern("[A-Za-z]{4,}");
        assertThat(ServerMessages.localize("IP_BLOCKED", "Too many attempts.", Map.of("minutes", 60))).contains("60");
        // Never English for an Arabic reader.
        assertThat(ServerMessages.localize("SOMETHING_NEW", "Brand new message.", null)).doesNotContain("Brand");
    }
}
