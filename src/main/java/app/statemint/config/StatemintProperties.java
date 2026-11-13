package app.statemint.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings under {@code statemint.*}. The LLM is optional: with no key, the built-in reader does all the work. */
@ConfigurationProperties("statemint")
public record StatemintProperties(Llm llm, int maxPages, int parsesPerMinute) {

    public record Llm(String apiKey, String baseUrl, String model, int timeoutSeconds, int maxChars) {
        public Llm {
            if (baseUrl == null || baseUrl.isBlank()) baseUrl = "https://api.groq.com/openai/v1";
            baseUrl = baseUrl.replaceAll("/+$", "");
            if (model == null || model.isBlank()) model = "llama-3.3-70b-versatile";
            if (timeoutSeconds <= 0) timeoutSeconds = 30;
            if (maxChars <= 0) maxChars = 12000;
        }

        public boolean enabled() { return apiKey != null && !apiKey.isBlank(); }
    }

    public StatemintProperties {
        if (llm == null) llm = new Llm(null, null, null, 0, 0);
        if (maxPages <= 0) maxPages = 50;
        if (parsesPerMinute <= 0) parsesPerMinute = 30;
    }
}
