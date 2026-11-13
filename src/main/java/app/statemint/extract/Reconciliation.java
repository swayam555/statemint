package app.statemint.extract;

import java.math.BigDecimal;
import java.util.List;

/**
 * Checks the numbers add up: opening + credits − debits should equal closing, and each printed running balance
 * should follow from the one before. status: balanced | mismatch | not_enough_data.
 */
public record Reconciliation(String status, BigDecimal totalCredits, BigDecimal totalDebits, BigDecimal expectedClosing,
                             BigDecimal difference, int rowsChecked, int rowsOff) {

    private static final BigDecimal CENT = new BigDecimal("0.01");

    public static Reconciliation of(BigDecimal opening, BigDecimal closing, List<Transaction> txns) {
        BigDecimal credits = BigDecimal.ZERO, debits = BigDecimal.ZERO;
        for (Transaction t : txns) {
            if (t.credit() != null) credits = credits.add(t.credit());
            if (t.debit() != null) debits = debits.add(t.debit());
        }
        int checked = 0, off = 0;
        BigDecimal prev = opening;
        for (Transaction t : txns) {
            if (prev != null && t.balance() != null) {
                checked++;
                BigDecimal exp = prev.add(RuleExtractor.nz(t.credit())).subtract(RuleExtractor.nz(t.debit()));
                if (exp.subtract(t.balance()).abs().compareTo(CENT) >= 0) off++;
            }
            prev = t.balance() != null ? t.balance() : prev == null ? null : prev.add(RuleExtractor.nz(t.credit())).subtract(RuleExtractor.nz(t.debit()));
        }
        if (opening == null || closing == null || txns.isEmpty())
            return new Reconciliation("not_enough_data", credits, debits, null, null, checked, off);
        BigDecimal expected = opening.add(credits).subtract(debits);
        BigDecimal diff = closing.subtract(expected);
        String status = diff.abs().compareTo(CENT) < 0 && off == 0 ? "balanced" : "mismatch";
        return new Reconciliation(status, credits, debits, expected, diff, checked, off);
    }
}
