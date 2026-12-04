package com.smartclinic.ai;

import tools.jackson.databind.ObjectMapper;
import com.smartclinic.ai.provider.AiModelProvider;
import com.smartclinic.ai.provider.OpenAiExternalProvider;
import com.smartclinic.ai.provider.PromptSpec;
import com.smartclinic.config.AppProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** OpenAI / Claude selection from the single config file, and the OpenAI call itself (against a local fake server). */
class ExternalProviderConfigTest {

    static AppProperties.Ai.External external(String provider, String model, String baseUrl) {
        return new AppProperties.Ai.External(true, provider, "sk-test", model, baseUrl);
    }

    @Test
    void defaultsFollowTheChosenProvider() {
        assertThat(external("openai", "", "").effectiveBaseUrl()).isEqualTo("https://api.openai.com");
        assertThat(external("openai", null, null).effectiveModel()).isEqualTo("gpt-4o-mini");
        assertThat(external("anthropic", "", "").effectiveBaseUrl()).isEqualTo("https://api.anthropic.com");
        assertThat(external(null, "", "").effectiveModel()).isEqualTo("claude-sonnet-4-6");   // Claude when not set (older configs)
        assertThat(external("OpenAI", "gpt-4.1", "https://proxy.example/").effectiveBaseUrl()).isEqualTo("https://proxy.example");
        assertThat(external("OpenAI", "gpt-4.1", "").effectiveModel()).isEqualTo("gpt-4.1");
    }

    @Test
    void openAiProviderCallsChatCompletionsWithTheKeyAndIsTreatedAsExternal() throws Exception {
        var path = new AtomicReference<String>();
        var auth = new AtomicReference<String>();
        var body = new AtomicReference<String>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            path.set(ex.getRequestURI().getPath());
            auth.set(ex.getRequestHeaders().getFirst("Authorization"));
            body.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = """
                    {"model":"gpt-4o-mini","choices":[{"message":{"content":"Summary [C]"}}],"usage":{"prompt_tokens":12,"completion_tokens":3}}
                    """.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
            var ai = new AppProperties.Ai(null, external("openai", "", base), false, Duration.ofSeconds(10), 60);
            var props = new AppProperties(null, null, null, null, null, null, null, null, null, null, null, ai, null, null, null);
            var provider = new OpenAiExternalProvider(props, tools.jackson.databind.json.JsonMapper.builder().build());

            var result = provider.complete(new PromptSpec("t", 1, "system text", "user text"), AiTask.HISTORY_SUMMARY, null);

            assertThat(provider.location()).isEqualTo(AiModelProvider.Location.EXTERNAL);   // → consent + de-identification apply
            assertThat(path.get()).isEqualTo("/v1/chat/completions");
            assertThat(auth.get()).isEqualTo("Bearer sk-test");
            assertThat(body.get()).contains("\"model\":\"gpt-4o-mini\"").contains("system text").contains("user text");
            assertThat(result.text()).isEqualTo("Summary [C]");
            assertThat(result.inputTokens()).isEqualTo(12);
        } finally {
            server.stop(0);
        }
    }
}
