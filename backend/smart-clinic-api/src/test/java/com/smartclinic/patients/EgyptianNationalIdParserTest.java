package com.smartclinic.patients;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.patients.domain.Gender;
import com.smartclinic.patients.identity.EgyptianNationalIdParser;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EgyptianNationalIdParserTest {
    private final EgyptianNationalIdParser parser = new EgyptianNationalIdParser();

    @Test
    void extractsBirthDateAndGender() {
        var r = parser.parse("29001010101234");
        assertThat(r.dateOfBirth()).isEqualTo(LocalDate.of(1990, 1, 1));
        assertThat(r.gender()).isEqualTo(Gender.MALE); // 13th digit 3 is odd
    }

    @Test
    void acceptsArabicIndicDigitsAndSpaces() {
        var r = parser.parse("٢٩٠٠١٠١ ٠١٠١٢٤٤");
        assertThat(r.normalized()).isEqualTo("29001010101244");
        assertThat(r.gender()).isEqualTo(Gender.FEMALE);
    }

    @Test
    void handles2000sCentury() {
        assertThat(parser.parse("30502280101234").dateOfBirth()).isEqualTo(LocalDate.of(2005, 2, 28));
    }

    @Test
    void rejectsImpossibleDate() {
        assertThatThrownBy(() -> parser.parse("29002300101234")).isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsUnknownGovernorate() {
        assertThatThrownBy(() -> parser.parse("29001019901234")).isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectsWrongLength() {
        assertThatThrownBy(() -> parser.parse("2900101010123")).isInstanceOf(BusinessException.class);
    }
}
