package com.smartclinic.payments.gateway;

import tools.jackson.databind.ObjectMapper;
import com.smartclinic.config.AppProperties;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Paymob transaction callbacks: HMAC-SHA512 over the documented fields in fixed order. */
class PaymobHmacTest {
    static final String SECRET = "paymob_hmac_test";
    final PaymobGateway gateway = new PaymobGateway(
            new AppProperties.Payments.Paymob(true, "https://accept.paymob.com", "sk", "pk", SECRET, "123"), tools.jackson.databind.json.JsonMapper.builder().build());

    static final String CALLBACK = """
            {"type":"TRANSACTION","obj":{"id":192036465,"pending":false,"amount_cents":30000,"success":true,"is_auth":false,
             "is_capture":false,"is_standalone_payment":true,"is_voided":false,"is_refunded":false,"is_3d_secure":true,
             "integration_id":4097558,"has_parent_transaction":false,"error_occured":false,"currency":"EGP","owner":1720431,
             "created_at":"2026-11-28T12:00:00.000000","order":{"id":217503754,"merchant_order_id":"6747abc"},
             "source_data":{"pan":"2346","type":"card","sub_type":"MasterCard"}}}""";

    /** Written out independently of the production field list, so the order itself is under test. */
    static final String CONCAT = "30000" + "2026-11-28T12:00:00.000000" + "EGP" + "false" + "false" + "192036465" + "4097558"
            + "true" + "false" + "false" + "false" + "true" + "false" + "217503754" + "1720431" + "false" + "2346"
            + "MasterCard" + "card" + "true";

    @Test
    void verifiesAndParsesSuccessfulTransaction() {
        assertThat(PaymobGateway.concatenated(readObj())).isEqualTo(CONCAT);
        String hmac = Hmac.hex("HmacSHA512", SECRET, CONCAT);
        var ev = gateway.verifyWebhook(Map.of(), Map.of("hmac", hmac), CALLBACK);
        assertThat(ev.status()).isEqualTo(PaymentGateway.EventStatus.PAID);
        assertThat(ev.providerReference()).isEqualTo("6747abc");
        assertThat(ev.amountMinor()).isEqualTo(30000);
        assertThat(ev.providerTransactionId()).isEqualTo("192036465");
    }

    @Test
    void rejectsTamperedAmountOrMissingHmac() {
        String hmac = Hmac.hex("HmacSHA512", SECRET, CONCAT);
        assertThatThrownBy(() -> gateway.verifyWebhook(Map.of(), Map.of("hmac", hmac), CALLBACK.replace("30000", "3")))
                .isInstanceOf(PaymentGateway.InvalidWebhookException.class);
        assertThatThrownBy(() -> gateway.verifyWebhook(Map.of(), Map.of(), CALLBACK))
                .isInstanceOf(PaymentGateway.InvalidWebhookException.class);
    }

    private tools.jackson.databind.JsonNode readObj() {
        try {
            return tools.jackson.databind.json.JsonMapper.builder().build().readTree(CALLBACK).path("obj");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
