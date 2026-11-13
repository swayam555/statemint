package app.statemint.api;

import app.statemint.extract.StatementResult;
import app.statemint.extract.StatementService;
import app.statemint.pdf.PdfText;
import app.statemint.pdf.SampleStatement;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

@RestController
public class StatementController {
    static final Set<String> PDF_TYPES = Set.of("application/pdf", "application/x-pdf", "application/acrobat", "applications/vnd.pdf");

    private final StatementService service;
    private final UploadLimiter limiter;

    public StatementController(StatementService service, UploadLimiter limiter) {
        this.service = service;
        this.limiter = limiter;
    }

    /**
     * Upload a statement PDF (multipart field {@code file}, optional {@code password}) and get its fields,
     * transactions and a reconciliation check back. {@code /api/parse-pdf} is kept as a short alias.
     */
    @PostMapping(path = {"/api/v1/statements/parse", "/api/parse-pdf"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public StatementResult parse(@RequestParam(value = "file", required = false) MultipartFile file,
                                 @RequestParam(value = "password", required = false) String password,
                                 HttpServletRequest req) throws IOException {
        if (file == null) throw bad("missing_file", "Attach the PDF in a form field called 'file'.");
        if (file.isEmpty()) throw bad("empty_file", "The uploaded file is empty.");
        String name = file.getOriginalFilename() == null ? "statement.pdf" : file.getOriginalFilename().replaceAll("[\\\\/]", "_");
        if (!name.toLowerCase(Locale.ROOT).endsWith(".pdf")) throw bad("not_pdf_extension", "Only .pdf files are accepted. Received: " + name);
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!PDF_TYPES.contains(type) && !type.equals("application/octet-stream"))
            throw bad("not_pdf_type", "Only PDF files are accepted. Received content type: " + (type.isEmpty() ? "none" : type));
        byte[] bytes = file.getBytes();
        if (!PdfText.looksLikePdf(bytes)) throw bad("not_pdf_content", "This file is named .pdf but isn't a PDF inside.");

        long wait = limiter.acquire(req.getRemoteAddr());
        if (wait > 0) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_requests", "Too many statements at once. Try again in " + wait + " seconds.");
        return service.process(name, bytes, password);
    }

    @GetMapping(value = "/api/v1/statements/sample.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> sample(@RequestParam(value = "password", required = false) String password) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + (password == null ? "sample-statement.pdf" : "sample-statement-locked.pdf") + "\"")
                .body(SampleStatement.pdf(password == null || password.isBlank() ? null : password));
    }

    private static ApiException bad(String code, String msg) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, msg);
    }
}
