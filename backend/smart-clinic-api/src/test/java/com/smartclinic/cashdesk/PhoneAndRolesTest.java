package com.smartclinic.cashdesk;

import com.smartclinic.authorization.Permission;
import com.smartclinic.authorization.SystemRole;
import com.smartclinic.notifications.whatsapp.PhoneNumbers;
import com.smartclinic.specialty.Specialties;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneAndRolesTest {
    @Test
    void localNumbersBecomeInternational() {
        assertThat(PhoneNumbers.international("0100 123 4567", "EG")).contains("201001234567");
        assertThat(PhoneNumbers.international("+20 100 123 4567", "EG")).contains("201001234567");
        assertThat(PhoneNumbers.international("00966501234567", "EG")).contains("966501234567");
        assertThat(PhoneNumbers.international("٠١٠٠١٢٣٤٥٦٧", "EG")).contains("201001234567");
        assertThat(PhoneNumbers.international("0501234567", "SA")).contains("966501234567");
        assertThat(PhoneNumbers.international("12", "EG")).isEmpty();
        assertThat(PhoneNumbers.international(null, "EG")).isEmpty();
    }

    @Test
    void secretaryTakesPaymentsButOnlyManagersAndDoctorsSeeReports() {
        assertThat(SystemRole.RECEPTIONIST.permissions()).contains(Permission.CASH_VIEW, Permission.CASH_MANAGE).doesNotContain(Permission.REPORTS_VIEW);
        assertThat(SystemRole.DOCTOR.permissions()).contains(Permission.CASH_VIEW, Permission.REPORTS_VIEW);
        assertThat(SystemRole.CLINIC_MANAGER.permissions()).contains(Permission.CASH_MANAGE, Permission.REPORTS_VIEW);
        assertThat(SystemRole.ACCOUNTANT.permissions()).contains(Permission.REPORTS_VIEW);
    }

    @Test
    void specialtyListKeepsTheTemplateCodes() {
        assertThat(Specialties.CODES).contains("GENERAL_PRACTICE", "CARDIOLOGY", "DERMATOLOGY", "PEDIATRICS", "ORTHOPEDICS", "NEUROLOGY")
                .hasSize(38).doesNotHaveDuplicates();
    }
}
