package app.statemint.extract;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One statement row. Exactly one of debit/credit is set; balance is the running balance if the statement prints it. */
public record Transaction(LocalDate date, String description, BigDecimal debit, BigDecimal credit, BigDecimal balance) {}
