package app.statemint.extract;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class RuleExtractorTest {

    @Test
    void separateDebitCreditColumnsWithValueDates() {
        String text = """
                HDFC BANK LIMITED
                Statement of account
                Customer Name : MR ARJUN RAO        Cust ID : 12345678
                Account No : 50100123456789
                Email : arjun.rao@example.in
                Statement From : 01/09/2026 To : 30/09/2026
                Date       Narration                       Value Dt   Withdrawal Amt.  Deposit Amt.  Closing Balance
                Opening Balance                                                                     10,000.00
                02/09/26   UPI-SWIGGY-PAYMENT              02/09/26   250.00                         9,750.00
                05/09/26   NEFT CR-ACME CORP SALARY        05/09/26                    50,000.00     59,750.00
                10/09/26   POS 4123XXXX AMAZON             10/09/26   1,999.00                       57,751.00
                           RETAIL INDIA
                30/09/26   INTEREST PAID TILL 30-SEP-2026  30/09/26                    41.25         57,792.25
                Closing Balance                                                                     57,792.25
                """;
        var r = RuleExtractor.extract(text);
        var f = r.fields();
        assertEquals("MR ARJUN RAO", f.name());
        assertEquals("arjun.rao@example.in", f.email());
        assertEquals("HDFC BANK LIMITED", f.bankName());
        assertEquals("XXXXXXXX6789", f.accountNumber());
        assertEquals(LocalDate.of(2026, 9, 1), f.periodFrom());
        assertEquals(LocalDate.of(2026, 9, 30), f.periodTo());
        assertEquals(new BigDecimal("10000.00"), f.openingBalance());
        assertEquals(new BigDecimal("57792.25"), f.closingBalance());
        assertEquals(4, r.transactions().size());
        var amazon = r.transactions().get(2);
        assertEquals("POS 4123XXXX AMAZON RETAIL INDIA", amazon.description());
        assertEquals(new BigDecimal("1999.00"), amazon.debit());
        assertNotNull(r.transactions().get(1).credit());
        assertEquals("balanced", Reconciliation.of(f.openingBalance(), f.closingBalance(), r.transactions()).status());
        assertTrue(r.warnings().isEmpty(), r.warnings().toString());
    }

    @Test
    void crDrSuffixesAndOverdraft() {
        String text = """
                Sahyadri Credit Union
                Name: Meera Joshi
                Opening Balance: 1,000.00 Cr
                01 Oct 2026  Card purchase            1,500.00 Dr     500.00 Dr
                04 Oct 2026  Transfer in              2,000.00 Cr   1,500.00 Cr
                Closing Balance: 1,500.00 Cr
                """;
        var r = RuleExtractor.extract(text);
        assertEquals("Meera Joshi", r.fields().name());
        assertEquals(new BigDecimal("1000.00"), r.fields().openingBalance());
        assertEquals(new BigDecimal("-500.00"), r.transactions().get(0).balance());
        assertEquals(new BigDecimal("1500.00"), r.transactions().get(0).debit());
        assertEquals(new BigDecimal("2000.00"), r.transactions().get(1).credit());
        assertEquals("balanced", Reconciliation.of(r.fields().openingBalance(), r.fields().closingBalance(), r.transactions()).status());
    }

    @Test
    void missingHeadlineBalancesAreWorkedOutFromRows() {
        String text = """
                Dear Ms. Kavya Iyer,
                Here is your statement.
                2026-10-01  Coffee            120.00   880.00
                2026-10-02  Salary credit   5,000.00 5,880.00
                """;
        var r = RuleExtractor.extract(text);
        assertEquals("Kavya Iyer", r.fields().name());
        assertEquals(new BigDecimal("1000.00"), r.fields().openingBalance());
        assertEquals(new BigDecimal("5880.00"), r.fields().closingBalance());
        assertEquals(3, r.warnings().size(), r.warnings().toString()); // first row's direction can't be checked without an opening balance
        assertTrue(r.warnings().getFirst().contains("guessed"));
        assertEquals(new BigDecimal("5000.00"), r.transactions().get(1).credit());
    }

    @Test
    void rowsWithoutBalanceUseCrDrOrWordsAndSayItWasAGuess() {
        String text = """
                Opening balance 2,000.00
                05/10/2026 Grocery store 300.00
                06/10/2026 Refund from shop 100.00 CR
                07/10/2026 Interest credit 10.00
                Closing balance 1,810.00
                """;
        var r = RuleExtractor.extract(text);
        var t = r.transactions();
        assertEquals(3, t.size());
        assertNotNull(t.get(0).debit());
        assertNotNull(t.get(1).credit());
        assertNotNull(t.get(2).credit());
        assertTrue(r.warnings().stream().anyMatch(w -> w.contains("guessed")), r.warnings().toString());
        assertEquals("balanced", Reconciliation.of(r.fields().openingBalance(), r.fields().closingBalance(), t).status());
    }

    @Test
    void mismatchIsReported() {
        var t = java.util.List.of(new Transaction(LocalDate.of(2026, 1, 2), "x", new BigDecimal("100"), null, new BigDecimal("900")));
        var rec = Reconciliation.of(new BigDecimal("1000"), new BigDecimal("950"), t);
        assertEquals("mismatch", rec.status());
        assertEquals(new BigDecimal("50"), rec.difference());
        assertEquals("not_enough_data", Reconciliation.of(null, new BigDecimal("1"), t).status());
    }

    @Test
    void masking() {
        assertEquals("XXXXXXXX4821", RuleExtractor.mask("50100 2387 4821"));
        assertEquals("XXXX1234", RuleExtractor.mask("XXXX-1234"));
        assertEquals("1234", RuleExtractor.mask("1234"));
    }
}
