package app.statemint.extract;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a statement's text without any AI: labelled fields ("Opening Balance: ..."), and transaction rows
 * that start with a date. Whether a row is money in or out is decided from the running balance when the
 * statement prints one (the most reliable signal), then from Cr/Dr markers, then from the column layout.
 */
public final class RuleExtractor {
    private RuleExtractor() {}

    public record Result(Fields fields, List<Transaction> transactions, List<String> warnings) {}

    private static final String SEP = "\\s*(?:[:\\-–]\\s*|\\s{2,}|\\s(?=[₹$€£\\d(]))";
    private static final Pattern NAME = Pattern.compile(
            "(?im)^\\s*(?:account\\s*holder(?:'s)?(?:\\s*name)?|customer\\s*name|account\\s*name|name\\s*of\\s*(?:the\\s*)?customer|name)\\s*[:\\-]\\s*(.+)$");
    private static final Pattern DEAR = Pattern.compile("(?im)^\\s*dear\\s+((?:mr|ms|mrs|dr)\\.?\\s+)?([A-Z][\\w.' -]{1,60}?)\\s*,\\s*$");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern ACCOUNT = Pattern.compile(
            "(?i)\\b(?:account|a/c|acct)\\.?\\s*(?:no\\.?|number|num|#)\\s*[:\\-]?\\s*([Xx*•\\d][Xx*•\\d -]{4,}[\\dXx*])");
    private static final Pattern BANK = Pattern.compile("(?i)\\b(bank|credit union|banking)\\b");
    private static final Pattern PERIOD = Pattern.compile(
            "(?i)(?:statement\\s*(?:period|for|from)|period|for\\s*the\\s*period|from)\\s*[:\\-]?\\s*(?:from\\s*)?(" + Dates.PATTERN + ")\\s*(?:to|till|until|through|-|–)\\s*:?\\s*(" + Dates.PATTERN + ")");
    private static final Pattern OPENING = Pattern.compile(
            "(?i)(?:opening\\s*balance|balance\\s*(?:b/?f|brought\\s*forward)|previous\\s*balance|beginning\\s*balance|starting\\s*balance|balance\\s*as\\s*on\\s*\\S+\\s*\\(opening\\))" + SEP + "(.*)");
    private static final Pattern CLOSING = Pattern.compile(
            "(?i)(?:closing\\s*balance|balance\\s*(?:c/?f|carried\\s*forward)|ending\\s*balance|final\\s*balance)" + SEP + "(.*)");
    private static final Pattern NOT_A_ROW = Pattern.compile(
            "(?i)opening\\s*balance|closing\\s*balance|brought\\s*forward|carried\\s*forward|b/f|c/f|statement\\s*period|page\\s+\\d|^\\s*total");
    private static final Pattern CREDIT_WORDS = Pattern.compile(
            "(?i)\\b(salary|credit(?:ed)?|refund|reversal|interest|deposit|received|cashback|dividend|neft\\s*cr|imps\\s*cr|upi\\s*cr|by\\s+transfer|cr)\\b");

    public static Result extract(String text) {
        List<String> warnings = new ArrayList<>();
        String[] lines = text.replace("\r", "").split("\n");

        String name = null;
        Matcher m = NAME.matcher(text);
        while (m.find() && name == null) {
            String v = cutAtLabel(column(m.group(1)));
            if (!v.isBlank() && !EMAIL.matcher(v).matches() && v.length() <= 80) name = v;
        }
        if (name == null && (m = DEAR.matcher(text)).find()) name = m.group(2).trim();

        String email = (m = EMAIL.matcher(text)).find() ? m.group() : null;

        String account = null;
        if ((m = ACCOUNT.matcher(text)).find()) account = mask(m.group(1));

        String bank = null;
        for (int i = 0; i < Math.min(lines.length, 10) && bank == null; i++) {
            String l = cutAtLabel(column(lines[i]));
            if (BANK.matcher(l).find() && l.length() <= 80 && !l.toLowerCase(Locale.ROOT).contains("statement")) bank = l;
        }

        LocalDate from = null, to = null;
        if ((m = PERIOD.matcher(text)).find()) {
            from = Dates.parse(m.group(1));
            to = Dates.parse(m.group(1 + 13));
            if (from != null && to != null && from.isAfter(to)) { LocalDate t = from; from = to; to = t; }
        }

        BigDecimal opening = labelled(OPENING, text);
        BigDecimal closing = labelled(CLOSING, text);
        List<Transaction> txns = transactions(lines, opening, warnings);

        // fill in a missing headline balance from the rows themselves
        if (opening == null && !txns.isEmpty() && txns.getFirst().balance() != null) {
            Transaction f = txns.getFirst();
            opening = f.balance().subtract(nz(f.credit())).add(nz(f.debit()));
            warnings.add("Opening balance was not printed; worked out from the first transaction.");
        }
        if (closing == null && !txns.isEmpty() && txns.getLast().balance() != null) {
            closing = txns.getLast().balance();
            warnings.add("Closing balance was not printed; taken from the last transaction's balance.");
        }

        Fields f = new Fields(name, email, bank, account, Amounts.currencyOf(text), from, to, opening, closing);
        return new Result(f, txns, warnings);
    }

    static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** The first column of a line laid out with wide gaps. */
    static String column(String s) {
        return s.trim().split("\\s{3,}|\\t")[0].trim();
    }

    private static final Pattern NEXT_LABEL = Pattern.compile(
            "(?i)\\s+(?:account\\s*(?:no|number|type)|a/c|acct|e-?mail|currency|customer\\s*(?:id|no)|cust\\s*id|cif|branch|ifsc|statement|period|mobile|phone|address|date|page)\\b.*$");

    /** Side-by-side fields come out as one line ("Name: Priya Sharma Account No: 123"); keep only the first value. */
    static String cutAtLabel(String v) {
        return NEXT_LABEL.matcher(v).replaceFirst("").trim();
    }

    static String mask(String raw) {
        String digits = raw.replaceAll("[\\s-]", "");
        if (digits.length() <= 4) return digits;
        String last4 = digits.substring(digits.length() - 4);
        return "X".repeat(Math.min(8, digits.length() - 4)) + last4;
    }

    private static BigDecimal labelled(Pattern p, String text) {
        Matcher m = p.matcher(text);
        while (m.find()) {
            String rest = m.group(1);
            // a table row such as "01/10/2026  Opening balance  45,210.50" puts the date first; amounts follow
            Amounts.Found a = Amounts.first(Dates.ANY.matcher(rest).replaceAll(" "));
            if (a != null) return a.debit() ? a.value().abs().negate() : a.value();
        }
        return null;
    }

    private static final Pattern TRAILING_DATE = Pattern.compile("\\s{2,}(?:" + Dates.PATTERN + ")\\s*$", Pattern.CASE_INSENSITIVE);

    private static List<Transaction> transactions(String[] lines, BigDecimal opening, List<String> warnings) {
        List<Transaction> out = new ArrayList<>();
        BigDecimal prev = opening;
        int guessed = 0;
        for (String raw : lines) {
            Matcher dm = Dates.LEADING.matcher(raw);
            if (!dm.find()) {
                // a wrapped description line continues the previous row
                if (!out.isEmpty() && !raw.isBlank() && Amounts.money(raw).isEmpty() && !NOT_A_ROW.matcher(raw).find() && raw.trim().length() < 60) {
                    Transaction last = out.removeLast();
                    out.add(new Transaction(last.date(), (last.description() + " " + raw.trim()).trim(), last.debit(), last.credit(), last.balance()));
                }
                continue;
            }
            LocalDate date = Dates.of(dm);
            if (date == null) continue;
            String rest = raw.substring(dm.end());
            Matcher vd = Dates.LEADING.matcher(rest); // optional value-date column
            if (vd.find()) rest = rest.substring(vd.end());
            if (NOT_A_ROW.matcher(rest).find()) continue;
            List<Amounts.Found> amts = Amounts.money(rest);
            if (amts.isEmpty()) continue;
            String desc = rest.substring(0, amts.getFirst().start());
            Matcher late = TRAILING_DATE.matcher(desc); // a value-date column printed after the narration
            if (late.find()) desc = desc.substring(0, late.start());
            desc = desc.trim().replaceAll("\\s{2,}", " ");
            if (desc.isEmpty()) desc = "(no description)";

            BigDecimal balance = null, amount;
            Boolean isCredit = null;
            if (amts.size() == 1) {
                Amounts.Found a = amts.getFirst();
                amount = a.value().abs();
                if (a.credit()) isCredit = true; else if (a.debit()) isCredit = false;
            } else {
                Amounts.Found bal = amts.getLast();
                balance = bal.debit() ? bal.value().abs().negate() : bal.value();
                List<Amounts.Found> moves = amts.subList(0, amts.size() - 1).stream().filter(x -> x.value().signum() != 0).toList();
                if (moves.isEmpty()) continue;
                Amounts.Found a = moves.getFirst();
                amount = a.value().abs();
                if (prev != null) {
                    if (prev.subtract(amount).subtract(balance).abs().compareTo(new BigDecimal("0.01")) < 0) isCredit = false;
                    else if (prev.add(amount).subtract(balance).abs().compareTo(new BigDecimal("0.01")) < 0) isCredit = true;
                }
                if (isCredit == null && (a.credit() || a.debit())) isCredit = a.credit();
                if (isCredit == null && amts.size() >= 3) {
                    // separate Debit and Credit columns: a zero/blank in one tells which this is
                    isCredit = amts.get(0).value().signum() == 0;
                }
            }
            if (isCredit == null) {
                isCredit = CREDIT_WORDS.matcher(desc).find();
                guessed++;
            }
            out.add(new Transaction(date, desc, isCredit ? null : amount, isCredit ? amount : null, balance));
            if (balance != null) prev = balance;
            else if (prev != null) prev = isCredit ? prev.add(amount) : prev.subtract(amount);
        }
        if (guessed > 0)
            warnings.add(guessed + " transaction" + (guessed == 1 ? "'s" : "s'") + " direction (money in or out) was guessed from the description.");
        return out;
    }
}
