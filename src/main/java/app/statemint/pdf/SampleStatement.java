package app.statemint.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

/** Builds a realistic demo statement (fictional bank and person) so the app can be tried without a real one. */
public final class SampleStatement {
    private SampleStatement() {}

    record Row(String date, String desc, String debit, String credit) {}

    static final List<Row> ROWS = List.of(
            new Row("01/10/2026", "NEFT CR-ACME TECHNOLOGIES-SALARY OCT", null, "92,000.00"),
            new Row("01/10/2026", "IMPS-RENT-MR K NAIR", "28,000.00", null),
            new Row("03/10/2026", "UPI-SWIGGY-BANGALORE", "642.00", null),
            new Row("05/10/2026", "BESCOM ELECTRICITY BILL", "1,830.00", null),
            new Row("07/10/2026", "UPI-BIGBASKET-GROCERIES", "2,345.50", null),
            new Row("09/10/2026", "ATM WDL-MG ROAD", "5,000.00", null),
            new Row("12/10/2026", "UPI-ZOMATO", "410.00", null),
            new Row("14/10/2026", "SIP-HDFC MF-NIFTY INDEX", "10,000.00", null),
            new Row("15/10/2026", "INTEREST CREDIT", null, "182.40"),
            new Row("18/10/2026", "UPI-UBER INDIA", "1,150.00", null),
            new Row("20/10/2026", "AMAZON PAY-REFUND", null, "1,299.00"),
            new Row("22/10/2026", "CREDIT CARD PAYMENT-XX9921", "14,870.25", null),
            new Row("25/10/2026", "UPI-FREELANCE-PIXELKITE STUDIO", null, "15,000.00"),
            new Row("28/10/2026", "DIWALI SHOPPING-MYNTRA", "6,499.00", null),
            new Row("30/10/2026", "AIRTEL POSTPAID", "799.00", null));

    public static final BigDecimal OPENING = new BigDecimal("45210.50");

    public static byte[] pdf() {
        return pdf(null);
    }

    /** @param password if not null, the PDF is encrypted with this user password (for trying the password flow). */
    public static byte[] pdf(String password) {
        DecimalFormat fmt = new DecimalFormat("#,##,##0.00", DecimalFormatSymbols.getInstance(Locale.ENGLISH));
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            var bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            var reg = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = 800;
                text(cs, bold, 16, 40, y, "Konkan Cooperative Bank Ltd.");
                text(cs, reg, 9, 40, y -= 14, "MG Road Branch, Bengaluru 560001  |  IFSC KCBL0000123");
                text(cs, bold, 12, 40, y -= 30, "Statement of Account");
                text(cs, reg, 10, 40, y -= 20, "Account Holder: Priya Sharma");
                text(cs, reg, 10, 330, y, "Account No: 50100 2387 4821");
                text(cs, reg, 10, 40, y -= 15, "Email: priya.sharma@example.com");
                text(cs, reg, 10, 330, y, "Currency: INR");
                text(cs, reg, 10, 40, y -= 15, "Statement Period: 01/10/2026 to 31/10/2026");
                text(cs, bold, 10, 40, y -= 25, "Opening Balance: INR " + fmt.format(OPENING));

                y -= 25;
                float[] x = {40, 110, 360, 440, 515};
                String[] head = {"Date", "Narration", "Debit", "Credit", "Balance"};
                for (int i = 0; i < head.length; i++) text(cs, bold, 9, i >= 2 ? right(x[i], head[i], bold, 9) : x[i], y, head[i]);
                cs.moveTo(40, y - 4); cs.lineTo(555, y - 4); cs.stroke();
                BigDecimal bal = OPENING;
                for (Row r : ROWS) {
                    y -= 17;
                    BigDecimal d = r.debit() == null ? BigDecimal.ZERO : new BigDecimal(r.debit().replace(",", ""));
                    BigDecimal c = r.credit() == null ? BigDecimal.ZERO : new BigDecimal(r.credit().replace(",", ""));
                    bal = bal.subtract(d).add(c);
                    text(cs, reg, 9, x[0], y, r.date());
                    text(cs, reg, 9, x[1], y, r.desc());
                    if (r.debit() != null) text(cs, reg, 9, right(x[2], r.debit(), reg, 9), y, r.debit());
                    if (r.credit() != null) text(cs, reg, 9, right(x[3], r.credit(), reg, 9), y, r.credit());
                    String b = fmt.format(bal);
                    text(cs, reg, 9, right(x[4], b, reg, 9), y, b);
                }
                cs.moveTo(40, y - 6); cs.lineTo(555, y - 6); cs.stroke();
                text(cs, bold, 10, 40, y -= 25, "Closing Balance: INR " + fmt.format(bal));
                text(cs, reg, 8, 40, 60, "This is a sample statement generated by Statemint for demonstration. Konkan Cooperative Bank is fictional.");
            }
            if (password != null) {
                var policy = new StandardProtectionPolicy(password + "-owner", password, new AccessPermission());
                policy.setEncryptionKeyLength(128);
                doc.protect(policy);
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static float right(float rightEdge, String s, PDType1Font f, float size) throws IOException {
        return rightEdge + 40 - f.getStringWidth(s) / 1000 * size;
    }

    private static void text(PDPageContentStream cs, PDType1Font f, float size, float x, float y, String s) throws IOException {
        cs.beginText();
        cs.setFont(f, size);
        cs.newLineAtOffset(x, y);
        cs.showText(s);
        cs.endText();
    }
}
