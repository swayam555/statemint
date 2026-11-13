package app.statemint.extract;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Dates as banks print them. Numeric dates are read day-first (Indian/European style) unless that is impossible. */
public final class Dates {
    private Dates() {}

    private static final String MON = "(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\\.?";
    public static final String PATTERN =
            "(\\d{4})-(\\d{1,2})-(\\d{1,2})"                                  // 2026-10-31
            + "|(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})"                // 31/10/2026, 31-10-26
            + "|(\\d{1,2})[ -]" + MON + "[ ,-]*(\\d{4}|\\d{2})"              // 31 Oct 2026, 31-Oct-26
            + "|" + MON + " (\\d{1,2}),? (\\d{4})";                          // Oct 31, 2026
    static final Pattern ANY = Pattern.compile("(?<![\\d/.-])(?:" + PATTERN + ")(?![\\d/])", Pattern.CASE_INSENSITIVE);
    static final Pattern LEADING = Pattern.compile("^\\s*(?:" + PATTERN + ")(?![\\d/])", Pattern.CASE_INSENSITIVE);

    private static final Map<String, Integer> MONTHS = Map.ofEntries(
            Map.entry("jan", 1), Map.entry("feb", 2), Map.entry("mar", 3), Map.entry("apr", 4), Map.entry("may", 5), Map.entry("jun", 6),
            Map.entry("jul", 7), Map.entry("aug", 8), Map.entry("sep", 9), Map.entry("oct", 10), Map.entry("nov", 11), Map.entry("dec", 12));

    private static int year(String y) {
        int v = Integer.parseInt(y);
        return y.length() == 2 ? 2000 + v : v;
    }

    private static int month(String name) {
        return MONTHS.get(name.substring(0, 3).toLowerCase(Locale.ROOT));
    }

    static LocalDate of(Matcher m) {
        try {
            if (m.group(1) != null) return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            if (m.group(4) != null) {
                int a = Integer.parseInt(m.group(4)), b = Integer.parseInt(m.group(5));
                int y = year(m.group(6));
                return b > 12 && a <= 12 ? LocalDate.of(y, a, b) : LocalDate.of(y, b, a);
            }
            if (m.group(7) != null) return LocalDate.of(year(m.group(9)), month(m.group(8)), Integer.parseInt(m.group(7)));
            return LocalDate.of(Integer.parseInt(m.group(12)), month(m.group(10)), Integer.parseInt(m.group(11)));
        } catch (DateTimeException | NumberFormatException e) {
            return null;
        }
    }

    public static LocalDate parse(String s) {
        if (s == null) return null;
        Matcher m = ANY.matcher(s.trim());
        return m.find() ? of(m) : null;
    }
}
