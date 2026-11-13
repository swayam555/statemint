package app.statemint.extract;

import app.statemint.config.StatemintProperties;
import app.statemint.pdf.PdfText;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
public class StatementService {
    private static final Logger log = LoggerFactory.getLogger(StatementService.class);
    private static final int PREVIEW = 4000;

    private final LlmExtractor llm;
    private final StatemintProperties props;

    public StatementService(LlmExtractor llm, StatemintProperties props) {
        this.llm = llm;
        this.props = props;
    }

    public StatementResult process(String fileName, byte[] pdf, String password) {
        long t0 = System.nanoTime();
        PdfText.Doc doc = PdfText.read(pdf, password, props.maxPages());
        RuleExtractor.Result rules = RuleExtractor.extract(doc.text());
        List<String> warnings = new ArrayList<>(rules.warnings());
        Fields fields = rules.fields();
        String via = "rules", raw = null;

        if (llm.enabled()) {
            try {
                LlmExtractor.Answer a = llm.extract(doc.text());
                raw = a.raw();
                fields = merge(a.fields(), rules.fields(), warnings);
                via = "ai";
            } catch (Exception e) {
                log.warn("AI extraction failed, using the built-in reader: {}", e.getMessage());
                warnings.add("The AI service couldn't be used (" + e.getMessage() + "), so the built-in reader was used.");
            }
        }

        Reconciliation rec = Reconciliation.of(fields.openingBalance(), fields.closingBalance(), rules.transactions());
        if ("mismatch".equals(rec.status()))
            warnings.add("The figures don't add up: opening + credits − debits differs from the closing balance by "
                    + rec.difference().toPlainString() + ". Some rows may have been missed or misread.");
        if (rules.transactions().isEmpty()) warnings.add("No transaction rows were recognised in this statement.");
        if (fields.openingBalance() == null) warnings.add("No opening balance was found.");
        if (fields.closingBalance() == null) warnings.add("No closing balance was found.");

        String text = doc.text().strip();
        return new StatementResult(fileName, doc.pages(), doc.encrypted(), via, "ai".equals(via) ? llm.model() : null,
                fields, rules.transactions(), rec, warnings, raw,
                text.length() > PREVIEW ? text.substring(0, PREVIEW) + "\n…" : text, (System.nanoTime() - t0) / 1_000_000);
    }

    /**
     * Text fields: the model's answer wins (it reads layout better). Balances: the labelled values found in the
     * text win when present, because they are copied verbatim; the model fills gaps. Disagreements are reported.
     */
    static Fields merge(Fields ai, Fields rules, List<String> warnings) {
        BigDecimal open = pick("opening balance", rules.openingBalance(), ai.openingBalance(), warnings);
        BigDecimal close = pick("closing balance", rules.closingBalance(), ai.closingBalance(), warnings);
        return new Fields(
                first(ai.name(), rules.name()),
                first(ai.email(), rules.email()), first(ai.bankName(), rules.bankName()), first(rules.accountNumber(), ai.accountNumber()),
                first(ai.currency(), rules.currency()), first(rules.periodFrom(), ai.periodFrom()), first(rules.periodTo(), ai.periodTo()), open, close);
    }

    private static <T> T first(T a, T b) {
        return a != null ? a : b;
    }

    private static BigDecimal pick(String label, BigDecimal fromText, BigDecimal fromAi, List<String> warnings) {
        if (fromText != null && fromAi != null && fromText.compareTo(fromAi) != 0)
            warnings.add("The AI read the " + label + " as " + fromAi.toPlainString() + " but the statement prints "
                    + fromText.toPlainString() + "; the printed value is used.");
        return fromText != null ? fromText : fromAi;
    }
}
