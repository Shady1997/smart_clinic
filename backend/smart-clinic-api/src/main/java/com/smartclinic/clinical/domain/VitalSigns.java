package com.smartclinic.clinical.domain;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/** All optional. Units are fixed (SI, mmHg) so values are comparable across clinics and countries. */
@Getter
@Setter
public class VitalSigns {
    @Min(40) @Max(300) private Integer systolicMmHg;
    @Min(20) @Max(200) private Integer diastolicMmHg;
    @Min(20) @Max(300) private Integer heartRateBpm;
    @Min(4) @Max(80) private Integer respiratoryRatePerMin;
    @DecimalMin("30.0") @DecimalMax("45.0") private BigDecimal temperatureC;
    @Min(50) @Max(100) private Integer oxygenSaturationPct;
    @DecimalMin("0.3") @DecimalMax("500") private BigDecimal weightKg;
    @DecimalMin("20") @DecimalMax("260") private BigDecimal heightCm;
}
