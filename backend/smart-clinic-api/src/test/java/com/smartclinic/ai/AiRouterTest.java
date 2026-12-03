package com.smartclinic.ai;

import com.smartclinic.ai.context.PatientContext;
import com.smartclinic.ai.provider.AiModelProvider;
import com.smartclinic.ai.provider.PromptSpec;
import com.smartclinic.ai.service.AiRouter;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiRouterTest {
    record Fake(Location location) implements AiModelProvider {
        public String modelName() { return location.name(); }
        public Completion complete(PromptSpec p, AiTask t, PatientContext c) { return null; }
    }

    static final AiModelProvider INTERNAL = new Fake(AiModelProvider.Location.INTERNAL);
    static final AiModelProvider EXTERNAL = new Fake(AiModelProvider.Location.EXTERNAL);
    static final AiModelProvider DEMO = new Fake(AiModelProvider.Location.DEMO);

    @Test
    void nothingWithoutOrganizationSwitchOrPatientConsent() {
        assertThatThrownBy(() -> AiRouter.route(List.of(INTERNAL), new AiRouter.Inputs(false, true, true, true)))
                .satisfies(e -> assertThat(((BusinessException) e).code()).isEqualTo(ErrorCode.AI_DISABLED));
        assertThatThrownBy(() -> AiRouter.route(List.of(INTERNAL), new AiRouter.Inputs(true, true, false, true)))
                .satisfies(e -> assertThat(((BusinessException) e).code()).isEqualTo(ErrorCode.AI_CONSENT_REQUIRED));
    }

    @Test
    void internalIsPreferredAndNeverDeidentifiedExternalAlwaysIs() {
        var r = AiRouter.route(List.of(EXTERNAL, INTERNAL, DEMO), new AiRouter.Inputs(true, true, true, true));
        assertThat(r.provider()).isSameAs(INTERNAL);
        assertThat(r.deidentify()).isFalse();

        var ext = AiRouter.route(List.of(EXTERNAL, DEMO), new AiRouter.Inputs(true, true, true, true));
        assertThat(ext.provider()).isSameAs(EXTERNAL);
        assertThat(ext.deidentify()).isTrue();
    }

    @Test
    void externalNeedsBothOrganizationPermissionAndPatientConsent() {
        assertThat(AiRouter.route(List.of(EXTERNAL, DEMO), new AiRouter.Inputs(true, false, true, true)).provider()).isSameAs(DEMO);
        assertThat(AiRouter.route(List.of(EXTERNAL, DEMO), new AiRouter.Inputs(true, true, true, false)).provider()).isSameAs(DEMO);
        assertThatThrownBy(() -> AiRouter.route(List.of(EXTERNAL), new AiRouter.Inputs(true, true, true, false)))
                .satisfies(e -> assertThat(((BusinessException) e).code()).isEqualTo(ErrorCode.AI_CONSENT_REQUIRED));
        assertThatThrownBy(() -> AiRouter.route(List.of(), new AiRouter.Inputs(true, true, true, true)))
                .satisfies(e -> assertThat(((BusinessException) e).code()).isEqualTo(ErrorCode.AI_UNAVAILABLE));
    }
}
