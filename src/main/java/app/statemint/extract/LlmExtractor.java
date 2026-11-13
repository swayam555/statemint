package app.statemint.extract;

import app.statemint.config.StatemintProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Asks an OpenAI-compatible chat model for the headline fields as JSON. Never trusted blindly: values are re-parsed. */
@Component
public class LlmExtractor {
    private static final Logger log = LoggerFactory.getLogger(LlmExtractor.class);
    static final String SYSTEM = "You read bank and card statements and reply with one JSON object only. Never invent values: use null when a field is not in the text.";
    static final String INSTRUCTIONS = """
            Extract these fields from the statement text below and reply with ONLY this JSON object:
            {
              "name": "account holder's name, or null",
              "email": "email address printed on the statement, or null",
              "bankName": "bank or issuer name, or null",
              "accountNumber": "account or card number as printed, or null",
              "currency": "ISO code such as INR, USD, EUR, or null",
              "periodFrom": "statement start date as YYYY-MM-DD, or null",
              "periodTo": "statement end date as YYYY-MM-DD, or null",
              "openingBalance": "opening balance as a plain number (negative if overdrawn), or null",
              "closingBalance": "closing balance as a plain number (negative if overdrawn), or null"
            }

            Statement text:
            """;

    public record Answer(Fields fields, String raw) {}

    private final StatemintProperties.Llm cfg;
    private final ObjectMapper json;
    private final HttpClient http;

    public LlmExtractor(StatemintProperties props, ObjectMapper json) {
        this.cfg = props.llm();
        this.json = json;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public boolean enabled() { return cfg.enabled(); }
    public String model() { return cfg.model(); }

    public Answer extract(String text) throws Exception {
        String body = text.length() > cfg.maxChars() ? text.substring(0, cfg.maxChars()) + "\n[…truncated]" : text;
        var payload = Map.of(
                "model", cfg.model(),
                "temperature", 0,
                "response_format", Map.of("type", "json_object"),
                "messages", new Object[]{Map.of("role", "system", "content", SYSTEM), Map.of("role", "user", "content", INSTRUCTIONS + body)});
        HttpRequest req = HttpRequest.newBuilder(URI.create(cfg.baseUrl() + "/chat/completions"))
                .timeout(Duration.ofSeconds(cfg.timeoutSeconds()))
                .header("Authorization", "Bearer " + cfg.apiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload)))
                .build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() / 100 != 2) {
            log.warn("LLM returned HTTP {}", res.statusCode());
            throw new IllegalStateException("the AI service answered HTTP " + res.statusCode());
        }
        String content = json.readTree(res.body()).path("choices").path(0).path("message").path("content").asString("");
        return new Answer(parse(content), content);
    }

    private static final Pattern OBJECT = Pattern.compile("\\{[\\s\\S]*\\}");

    /** Reads the model's JSON (tolerating code fences or chatter around it) into validated fields. */
    Fields parse(String content) {
        Matcher m = OBJECT.matcher(content == null ? "" : content);
        if (!m.find()) throw new IllegalArgumentException("the AI reply had no JSON object");
        JsonNode n = json.readTree(m.group());
        return new Fields(str(n, "name"), email(str(n, "email")), str(n, "bankName"), acct(str(n, "accountNumber")),
                currency(str(n, "currency")), date(str(n, "periodFrom")), date(str(n, "periodTo")),
                num(n.get("openingBalance")), num(n.get("closingBalance")));
    }

    private static String str(JsonNode n, String k) {
        JsonNode v = n.get(k);
        if (v == null || v.isNull()) return null;
        String s = v.asString("").trim();
        return s.isEmpty() || s.equalsIgnoreCase("null") || s.equalsIgnoreCase("n/a") ? null : s;
    }

    private static String email(String s) {
        return s != null && s.matches("[^@\\s]+@[^@\\s]+\\.[A-Za-z]{2,}") ? s : null;
    }

    private static String acct(String s) {
        return s == null || s.replaceAll("[^0-9Xx*]", "").length() < 4 ? null : RuleExtractor.mask(s.replaceAll("[^0-9Xx*]", ""));
    }

    private static String currency(String s) {
        return s != null && s.matches("[A-Za-z]{3}") ? s.toUpperCase() : null;
    }

    private static LocalDate date(String s) {
        return Dates.parse(s);
    }

    private static BigDecimal num(JsonNode v) {
        if (v == null || v.isNull()) return null;
        if (v.isNumber()) return v.decimalValue();
        return Amounts.parse(v.asString(""));
    }
}
