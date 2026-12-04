package com.smartclinic.followup;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FollowUpRulesTest {
    final FollowUpAnswerer answerer = new FollowUpAnswerer(List.of(), tools.jackson.databind.json.JsonMapper.builder().build());

    @Test
    void answersMustBeCoveredAndCiteRealInstructions() {
        assertThat(answerer.parse("{\"covered\": true, \"answer\": \"Shower from tomorrow\", \"citations\": [\"I2\"]}", 3, "DEMO").covered()).isTrue();
        assertThat(answerer.parse("{\"covered\": true, \"answer\": \"Take ibuprofen\", \"citations\": []}", 3, "DEMO").covered()).isFalse();
        assertThat(answerer.parse("{\"covered\": true, \"answer\": \"x\", \"citations\": [\"I9\"]}", 3, "DEMO").covered()).isFalse();
        assertThat(answerer.parse("Sure! You can take ibuprofen.", 3, "DEMO").covered()).isFalse();
        assertThat(answerer.parse("{\"covered\": false, \"answer\": \"\"}", 3, "DEMO").covered()).isFalse();
    }

    @Test
    void instructionsAreSplitIntoNumberedStatements() {
        var items = FollowUpAnswerer.split("1. Take Panadol every 6 hours if fever.\n- Drink plenty of water\n\n• Shower from tomorrow");
        assertThat(items).containsExactly("Take Panadol every 6 hours if fever.", "Drink plenty of water", "Shower from tomorrow");
    }
}
