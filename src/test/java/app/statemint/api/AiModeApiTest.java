package app.statemint.api;

import app.statemint.pdf.SampleStatement;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** AI mode against a fake OpenAI-compatible server: merging, disagreement warnings and fallbacks. */
@SpringBootTest
@AutoConfigureMockMvc
class AiModeApiTest {
    static final AtomicReference<String> REPLY = new AtomicReference<>();
    static final AtomicReference<Integer> STATUS = new AtomicReference<>(200);
    static final AtomicReference<String> LAST_REQUEST = new AtomicReference<>();
    static final HttpServer SERVER;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        SERVER.createContext("/v1/chat/completions", ex -> {
            LAST_REQUEST.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8) + "\nAUTH:" + ex.getRequestHeaders().getFirst("Authorization"));
            String content = REPLY.get().replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
            byte[] body = ("{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"" + content + "\"}}]}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(STATUS.get(), body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        SERVER.start();
    }

    @AfterAll
    static void stop() { SERVER.stop(0); }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("statemint.llm.api-key", () -> "test-key");
        r.add("statemint.llm.base-url", () -> "http://127.0.0.1:" + SERVER.getAddress().getPort() + "/v1");
        r.add("statemint.llm.model", () -> "fake-model");
        r.add("statemint.parses-per-minute", () -> "1000");
    }

    @Autowired
    MockMvc mvc;

    private org.springframework.test.web.servlet.ResultActions parse() throws Exception {
        return mvc.perform(multipart("/api/v1/statements/parse").file(new MockMultipartFile("file", "s.pdf", "application/pdf", SampleStatement.pdf())));
    }

    @Test
    void aiAnswerIsUsedForTextAndPrintedBalancesWin() throws Exception {
        STATUS.set(200);
        REPLY.set("""
                Here you go:
                ```json
                {"name":"Priya Sharma (from AI)","email":"not-an-email","bankName":"Konkan Co-op Bank","accountNumber":"50100 2387 4821",
                 "currency":"inr","periodFrom":"2026-10-01","periodTo":"2026-10-31","openingBalance":"45,210.50","closingBalance":99999}
                ```""");
        parse().andExpect(status().isOk())
                .andExpect(jsonPath("$.extractedBy").value("ai"))
                .andExpect(jsonPath("$.model").value("fake-model"))
                .andExpect(jsonPath("$.fields.name").value("Priya Sharma (from AI)"))
                .andExpect(jsonPath("$.fields.bankName").value("Konkan Co-op Bank"))
                .andExpect(jsonPath("$.fields.email").value("priya.sharma@example.com")) // invalid AI email ignored
                .andExpect(jsonPath("$.fields.currency").value("INR"))
                .andExpect(jsonPath("$.fields.closingBalance").value(82146.15))     // printed value wins
                .andExpect(jsonPath("$.warnings", hasItem(containsString("closing balance as 99999"))))
                .andExpect(jsonPath("$.reconciliation.status").value("balanced"))
                .andExpect(jsonPath("$.llmOutput", containsString("Priya Sharma (from AI)")));
        org.junit.jupiter.api.Assertions.assertTrue(LAST_REQUEST.get().contains("AUTH:Bearer test-key"));
        org.junit.jupiter.api.Assertions.assertTrue(LAST_REQUEST.get().contains("json_object"));
        org.junit.jupiter.api.Assertions.assertTrue(LAST_REQUEST.get().contains("Statement of Account"));
    }

    @Test
    void garbageFromTheModelFallsBackToTheBuiltInReader() throws Exception {
        STATUS.set(200);
        REPLY.set("Sorry, I can't help with that.");
        parse().andExpect(status().isOk())
                .andExpect(jsonPath("$.extractedBy").value("rules"))
                .andExpect(jsonPath("$.fields.name").value("Priya Sharma"))
                .andExpect(jsonPath("$.warnings[0]", containsString("built-in reader was used")));
    }

    @Test
    void serviceErrorsFallBackToo() throws Exception {
        STATUS.set(500);
        REPLY.set("{}");
        parse().andExpect(status().isOk())
                .andExpect(jsonPath("$.extractedBy").value("rules"))
                .andExpect(jsonPath("$.warnings[0]", containsString("HTTP 500")));
    }
}
