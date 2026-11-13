package app.statemint.api;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;

final class TestPdfs {
    private TestPdfs() {}

    /** A PDF with the given number of pages, each holding the given lines (none = an image-only/scanned look). */
    static byte[] pages(int n, String... lines) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < n; i++) {
                PDPage p = new PDPage();
                doc.addPage(p);
                if (lines.length > 0) try (PDPageContentStream cs = new PDPageContentStream(doc, p)) {
                    float y = 740;
                    for (String l : lines) {
                        cs.beginText();
                        cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
                        cs.newLineAtOffset(40, y -= 16);
                        cs.showText(l);
                        cs.endText();
                    }
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
