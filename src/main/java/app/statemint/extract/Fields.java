package app.statemint.extract;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The headline fields of a statement. Any of them may be null when not found. */
public record Fields(String name, String email, String bankName, String accountNumber, String currency,
                     LocalDate periodFrom, LocalDate periodTo, BigDecimal openingBalance, BigDecimal closingBalance) {

    public static final Fields EMPTY = new Fields(null, null, null, null, null, null, null, null, null);

    public Fields withOpening(BigDecimal v) {
        return new Fields(name, email, bankName, accountNumber, currency, periodFrom, periodTo, v, closingBalance);
    }

    public Fields withClosing(BigDecimal v) {
        return new Fields(name, email, bankName, accountNumber, currency, periodFrom, periodTo, openingBalance, v);
    }
}
