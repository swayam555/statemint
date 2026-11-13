package app.statemint.api;

import app.statemint.config.StatemintProperties;
import app.statemint.extract.LlmExtractor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class MetaController {
    private final LlmExtractor llm;
    private final StatemintProperties props;
    private final DataSize maxFile;

    public MetaController(LlmExtractor llm, StatemintProperties props, @Value("${spring.servlet.multipart.max-file-size}") DataSize maxFile) {
        this.llm = llm;
        this.props = props;
        this.maxFile = maxFile;
    }

    @GetMapping("/api/v1/health")
    public Map<String, Object> health() {
        return Map.of("status", "UP", "service", "statemint", "version", "1.0.0");
    }

    @GetMapping("/api/v1/meta")
    public Map<String, Object> meta() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ai", Map.of("enabled", llm.enabled(), "model", llm.enabled() ? llm.model() : ""));
        m.put("maxFileMb", maxFile.toMegabytes());
        m.put("maxPages", props.maxPages());
        m.put("stored", false);
        return m;
    }
}
