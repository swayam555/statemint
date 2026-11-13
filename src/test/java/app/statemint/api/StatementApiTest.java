package app.statemint.api;

import app.statemint.pdf.SampleStatement;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {"statemint.llm.api-key=", "statemint.max-pages=3", "statemint.parses-per-minute=1000"})
class StatementApiTest {
    @Autowired
    MockMvc mvc;

    ResultActions upload(String name, String type, byte[] bytes, String password) throws Exception {
        var req = multipart("/api/v1/statements/parse").file(new MockMultipartFile("file", name, type, bytes));
        if (password != null) req.param("password", password);
        return mvc.perform(req);
    }

    @Test
    void readsTheSampleStatementCompletely() throws Exception {
        upload("oct.pdf", "application/pdf", SampleStatement.pdf(), null)
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.extractedBy").value("rules"))
                .andExpect(jsonPath("$.pages").value(1))
                .andExpect(jsonPath("$.fields.name").value("Priya Sharma"))
                .andExpect(jsonPath("$.fields.email").value("priya.sharma@example.com"))
                .andExpect(jsonPath("$.fields.bankName").value("Konkan Cooperative Bank Ltd."))
                .andExpect(jsonPath("$.fields.accountNumber").value("XXXXXXXX4821"))
                .andExpect(jsonPath("$.fields.currency").value("INR"))
                .andExpect(jsonPath("$.fields.periodFrom").value("2026-10-01"))
                .andExpect(jsonPath("$.fields.periodTo").value("2026-10-31"))
                .andExpect(jsonPath("$.fields.openingBalance").value(45210.50))
                .andExpect(jsonPath("$.fields.closingBalance").value(82146.15))
                .andExpect(jsonPath("$.transactions.length()").value(15))
                .andExpect(jsonPath("$.transactions[0].credit").value(92000.00))
                .andExpect(jsonPath("$.transactions[1].debit").value(28000.00))
                .andExpect(jsonPath("$.reconciliation.status").value("balanced"))
                .andExpect(jsonPath("$.reconciliation.rowsChecked").value(15))
                .andExpect(jsonPath("$.warnings.length()").value(0))
                .andExpect(jsonPath("$.textPreview", containsString("Statement of Account")))
                .andExpect(jsonPath("$.llmOutput").doesNotExist());
    }

    @Test
    void shortAliasWorksToo() throws Exception {
        mvc.perform(multipart("/api/parse-pdf").file(new MockMultipartFile("file", "s.pdf", "application/pdf", SampleStatement.pdf())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fields.name").value("Priya Sharma"));
    }

    @Test
    void passwordProtectedStatements() throws Exception {
        byte[] locked = SampleStatement.pdf("secret1990");
        upload("locked.pdf", "application/pdf", locked, null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("password_required"));
        upload("locked.pdf", "application/pdf", locked, "nope").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("wrong_password"));
        upload("locked.pdf", "application/pdf", locked, "secret1990").andExpect(status().isOk())
                .andExpect(jsonPath("$.encrypted").value(true)).andExpect(jsonPath("$.reconciliation.status").value("balanced"));
        mvc.perform(get("/api/v1/statements/sample.pdf?password=x")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("sample-statement-locked.pdf")));
    }

    @Test
    void uploadValidation() throws Exception {
        upload("notes.txt", "text/plain", "hello".getBytes(), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("not_pdf_extension"));
        upload("s.pdf", "text/plain", SampleStatement.pdf(), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("not_pdf_type"))
                .andExpect(jsonPath("$.message", containsString("text/plain")));
        upload("fake.pdf", "application/pdf", "not a pdf at all".getBytes(), null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("not_pdf_content"));
        upload("empty.pdf", "application/pdf", new byte[0], null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("empty_file"));
        upload("bin.pdf", "application/octet-stream", SampleStatement.pdf(), null).andExpect(status().isOk());
        mvc.perform(multipart("/api/v1/statements/parse").param("x", "y")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("missing_file"));
        byte[] broken = "%PDF-1.7\n garbage garbage".getBytes();
        upload("broken.pdf", "application/pdf", broken, null).andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.error").value("unreadable_pdf"));
    }

    @Test
    void scannedAndOversizedDocuments() throws Exception {
        upload("scan.pdf", "application/pdf", TestPdfs.pages(1), null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("no_text"));
        upload("long.pdf", "application/pdf", TestPdfs.pages(4, "page"), null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error").value("too_many_pages")).andExpect(jsonPath("$.message", containsString("limit is 3")));
    }

    @Test
    void notAStatementStillAnswersWithWarnings() throws Exception {
        upload("letter.pdf", "application/pdf", TestPdfs.pages(1, "Dear Sir, thank you for your letter about the meeting.", "We will reply soon."), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions.length()").value(0))
                .andExpect(jsonPath("$.reconciliation.status").value("not_enough_data"))
                .andExpect(jsonPath("$.warnings", hasItem("No transaction rows were recognised in this statement.")));
    }

    @Test
    void metaAndHealth() throws Exception {
        mvc.perform(get("/api/v1/meta")).andExpect(jsonPath("$.ai.enabled").value(false)).andExpect(jsonPath("$.maxFileMb").value(10))
                .andExpect(jsonPath("$.stored").value(false));
        mvc.perform(get("/api/v1/health")).andExpect(jsonPath("$.status").value("UP"));
    }
}
