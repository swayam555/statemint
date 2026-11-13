package app.statemint.extract;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Money as printed on statements: ₹1,23,456.78 · Rs. 500 · (1,200.00) · 2,000.00 Cr · 350.00 Dr · -75.10 */
public final class Amounts {
    private Amounts() {}

    private static final String SYMBOL = "(?:₹|Rs\\.?|INR|USD|EUR|GBP|\\$|€|£)";
    /** Any amount (used after a label such as "Opening Balance:"). */
    static final Pattern ANY = Pattern.compile(
            "(?<![\\w.,])(\\()?(-)?\\s?" + SYMBOL + "?\\s?(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)\\)?(?:\\s?(Cr|CR|cr|Dr|DR|dr)\\b)?(?![\\w,]|\\.\\d)");
    /** Amounts with exactly two decimals: what transaction rows use. Avoids picking up reference numbers. */
    static final Pattern MONEY = Pattern.compile(
            "(?<![\\w.,/-])(\\()?(-)?\\s?" + SYMBOL + "?\\s?(\\d{1,3}(?:,\\d{2,3})+\\.\\d{2}|\\d+\\.\\d{2})\\)?(?:\\s?(Cr|CR|cr|Dr|DR|dr)\\b)?(?![\\w,]|\\.\\d)");

    /** A found amount: value (sign applied for "(..)", "-" and "Dr" on balances), the raw text and its suffix. */
    public record Found(BigDecimal value, String text, String suffix, int start, int end) {
        public boolean credit() { return suffix != null && suffix.equalsIgnoreCase("cr"); }
        public boolean debit() { return suffix != null && suffix.equalsIgnoreCase("dr"); }
    }

    static Found from(Matcher m) {
        BigDecimal v = new BigDecimal(m.group(3).replace(",", ""));
        if (m.group(1) != null || m.group(2) != null) v = v.negate();
        return new Found(v, m.group().trim(), m.group(4), m.start(), m.end());
    }

    public static List<Found> money(String s) {
        List<Found> out = new ArrayList<>();
        Matcher m = MONEY.matcher(s);
        while (m.find()) out.add(from(m));
        return out;
    }

    public static Found first(String s) {
        Matcher m = ANY.matcher(s);
        return m.find() ? from(m) : null;
    }

    /** Parse one value such as "₹ 1,20,000.50" or "(300.00)"; null if it isn't an amount. */
    public static BigDecimal parse(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        Matcher m = ANY.matcher(t);
        if (!m.find() || m.start() > 2) return null;
        Found f = from(m);
        return f.debit() ? f.value().abs().negate() : f.value();
    }

    public static String currencyOf(String text) {
        int inr = count(text, "₹|\\bINR\\b|\\bRs\\.?(?=\\s?\\d)|\\brupees?\\b");
        int usd = count(text, "\\$\\s?\\d|\\bUSD\\b");
        int eur = count(text, "€|\\bEUR\\b");
        int gbp = count(text, "£|\\bGBP\\b");
        int max = Math.max(Math.max(inr, usd), Math.max(eur, gbp));
        if (max == 0) return null;
        return max == inr ? "INR" : max == usd ? "USD" : max == eur ? "EUR" : "GBP";
    }

    private static int count(String text, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.CASE_INSENSITIVE).matcher(text);
        int n = 0;
        while (m.find()) n++;
        return n;
    }
}
