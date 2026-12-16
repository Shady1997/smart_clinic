package com.smartclinic.reception;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * The secret link of a clinic's waiting-room screen and door QR code (/tv/{token}, /checkin/{token}). The screen
 * shows numbers and doctors only, never patient names. Reception can replace the token at any time.
 */
@Getter
@Setter
@Document("clinic_displays")
public class ClinicDisplay {
    @Id
    private String clinicId;
    @Indexed(unique = true)
    private String token;
    private Instant createdAt;
}
