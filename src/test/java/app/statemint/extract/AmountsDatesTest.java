package app.statemint.extract;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class AmountsDatesTest {
    @Test
    void amounts() {
        assertEquals(new BigDecimal("123456.78"), Amounts.parse("₹1,23,456.78"));
        assertEquals(new BigDecimal("500"), Amounts.parse("Rs. 500"));
        assertEquals(new BigDecimal("5000.00"), Amounts.parse("INR 5,000.00"));
        assertEquals(new BigDecimal("-1200.00"), Amounts.parse("(1,200.00)"));
        assertEquals(new BigDecimal("-350.00"), Amounts.parse("350.00 Dr"));
        assertEquals(new BigDecimal("2000.00"), Amounts.parse("2,000.00 Cr"));
        assertEquals(new BigDecimal("-75.10"), Amounts.parse("-75.10"));
        assertEquals(new BigDecimal("1234567.00"), Amounts.parse("$1,234,567.00"));
        assertNull(Amounts.parse("n/a"));
        assertNull(Amounts.parse(""));
    }

    @Test
    void moneyInARowIgnoresReferenceNumbersAndDates() {
        var found = Amounts.money("UPI/412345678901/SWIGGY 01/10/2026   642.00      1,08,568.50");
        assertEquals(2, found.size());
        assertEquals(new BigDecimal("642.00"), found.get(0).value());
        assertEquals(new BigDecimal("108568.50"), found.get(1).value());
    }

    @Test
    void currency() {
        assertEquals("INR", Amounts.currencyOf("Balance ₹ 4,000 and Rs. 200"));
        assertEquals("USD", Amounts.currencyOf("Ending balance $1,200.00"));
        assertEquals("EUR", Amounts.currencyOf("Saldo € 12,00 EUR"));
        assertNull(Amounts.currencyOf("no money here"));
    }

    @Test
    void dates() {
        assertEquals(LocalDate.of(2026, 10, 31), Dates.parse("31/10/2026"));
        assertEquals(LocalDate.of(2026, 10, 5), Dates.parse("05-10-26"));
        assertEquals(LocalDate.of(2026, 10, 31), Dates.parse("2026-10-31"));
        assertEquals(LocalDate.of(2026, 10, 3), Dates.parse("03 Oct 2026"));
        assertEquals(LocalDate.of(2026, 9, 3), Dates.parse("03-Sept-2026"));
        assertEquals(LocalDate.of(2026, 10, 31), Dates.parse("Oct 31, 2026"));
        assertEquals(LocalDate.of(2026, 10, 31), Dates.parse("10/31/2026")); // US order when day-first is impossible
        assertNull(Dates.parse("31/02/2026"));
        assertNull(Dates.parse("hello"));
    }
}
