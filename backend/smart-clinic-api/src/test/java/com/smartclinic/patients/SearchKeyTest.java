package com.smartclinic.patients;

import com.smartclinic.patients.service.SearchKeys;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SearchKeyTest {
    @Test
    void arabicVariantsFoldTogether() {
        assertThat(SearchKeys.of("أحمد")).isEqualTo(SearchKeys.of("احمد"));
        assertThat(SearchKeys.of("إبراهيم")).isEqualTo(SearchKeys.of("ابراهيم"));
        assertThat(SearchKeys.of("فاطمة")).isEqualTo(SearchKeys.of("فاطمه"));
        assertThat(SearchKeys.of("مُحَمَّد")).isEqualTo(SearchKeys.of("محمد"));
        assertThat(SearchKeys.of("مصطفى")).isEqualTo(SearchKeys.of("مصطفي"));
        assertThat(SearchKeys.of("عبـــد")).isEqualTo(SearchKeys.of("عبد"));
    }

    @Test
    void latinCaseAccentsAndSpacesFold() {
        assertThat(SearchKeys.of("  Zoë   Saleh ")).isEqualTo("zoe saleh");
        assertThat(SearchKeys.of("JOSÉ")).isEqualTo("jose");
    }

    @Test
    void nullStaysNull() {
        assertThat(SearchKeys.of(null)).isNull();
    }
}
