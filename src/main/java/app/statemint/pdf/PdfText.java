package app.statemint.pdf;

import app.statemint.api.ApiException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;

import java.io.IOException;

/** Opens a PDF (with an optional password) and returns its text, laid out line by line in reading order. */
public final class PdfText {
    private PdfText() {}

    public record Doc(String text, int pages, boolean encrypted) {}

    public static boolean looksLikePdf(byte[] bytes) {
        // the header may follow a few junk bytes; PDF readers accept it within the first 1 KB
        int limit = Math.min(bytes.length - 5, 1024);
        for (int i = 0; i <= limit; i++)
            if (bytes[i] == '%' && bytes[i + 1] == 'P' && bytes[i + 2] == 'D' && bytes[i + 3] == 'F' && bytes[i + 4] == '-') return true;
        return false;
    }

    public static Doc read(byte[] bytes, String password, int maxPages) {
        try (PDDocument doc = password == null || password.isEmpty() ? Loader.loadPDF(bytes) : Loader.loadPDF(bytes, password)) {
            int pages = doc.getNumberOfPages();
            if (pages == 0) throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "empty_pdf", "The PDF has no pages.");
            if (pages > maxPages) throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "too_many_pages",
                    "The PDF has " + pages + " pages; the limit is " + maxPages + ". Split it into smaller statements.");
            if (!doc.getCurrentAccessPermission().canExtractContent() && doc.isEncrypted())
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "copy_protected", "This PDF doesn't allow its text to be read.");
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            String text = stripper.getText(doc);
            if (text.replaceAll("\\s", "").length() < 20)
                throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "no_text",
                        "This PDF has no readable text. It looks scanned (an image); scanned statements aren't supported yet.");
            return new Doc(text, pages, doc.isEncrypted());
        } catch (InvalidPasswordException e) {
            boolean tried = password != null && !password.isEmpty();
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, tried ? "wrong_password" : "password_required",
                    tried ? "That password didn't open the PDF. Check it and try again."
                          : "This PDF is password-protected. Enter its password (banks often use part of your name or date of birth).");
        } catch (IOException e) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "unreadable_pdf", "The file couldn't be read as a PDF. It may be damaged.");
        }
    }
}
