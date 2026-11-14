# Feature map

This file lists every feature of the reference design Statemint was built to cover: a Spring Boot PDF reader that extracts text with PDFBox and asks OpenAI for a statement's name, email and balances, with a small dark-themed page. For each feature it shows where Statemint implements it and how it was tested.

Tests are marked:
- **T**: `./mvnw test` (20 tests, including AI mode against a fake OpenAI-compatible server);
- **B**: checked by hand in the browser;
- **A**: checked by hand against the live API.

| Reference feature | In Statemint | Tested |
|---|---|---|
| `POST /api/parse-pdf` (multipart `file`, up to 10 MB) | Same path, kept as an alias of `POST /api/v1/statements/parse`. An optional `password` field opens locked PDFs | T, A, B |
| Returns name, email, opening balance and closing balance | Same fields, plus bank, masked account number, currency, statement period and every transaction (date, description, debit or credit, running balance) | T, A, B |
| — | Reconciliation: opening + credits − debits must equal closing, and each row's running balance must follow from the one before. The result is `balanced` or shows the difference and the rows that are off | T, A, B |
| Text extraction with Apache PDFBox | PDFBox 3, in reading order. Password-protected, scanned (image-only), over-the-page-limit, broken and copy-protected files are refused with a clear code | T, A |
| GPT through OpenAI with a JSON-only prompt | Optional AI mode with any OpenAI-compatible API (`STATEMINT_LLM_API_KEY`; Groq `llama-3.3-70b-versatile` by default). Its answers are validated. Names and labels come from the AI; money comes from the balances printed on the statement, with a warning if they disagree | T (fake server) |
| Raw LLM text returned when the JSON can't be parsed | The built-in result is used instead, with a warning explaining why. `textPreview` shows the extracted text | T |
| Dummy mode when no API key is set | A built-in reader that does the full job without a key: labelled fields, several date styles, Indian or Western grouping, `₹`/`Rs.`/`INR`/`$`/`€`, `Cr`/`Dr` and bracketed negatives, wrapped narrations | T, A, B |
| Validation: empty file 400, not a PDF 400, no `.pdf` extension 400, over 10 MB 413 | Same, with codes (`missing_file`, `empty_file`, `not_pdf_extension`, `not_pdf_type`, `not_pdf_content`, `file_too_large`), plus `415` and the `422` codes for locked or unreadable PDFs | T, A |
| — | Per-client limit of 30 parses per minute (`429`). A retest got 30 × 200, then 429 | A |
| API key from an environment variable | `STATEMINT_LLM_API_KEY`, or `GROQ_API_KEY` / `OPENAI_API_KEY` | T |
| — | `GET /api/v1/statements/sample.pdf` (with `?password=` for a locked copy), `GET /api/v1/meta`, `GET /api/v1/health` | A, B |
| — | Files are read in memory and never stored; responses are `no-store`; account numbers are masked to the last four digits | A |
| Minimal dark-themed upload page | Upload or "Try a sample", a password prompt for locked files, summary cards, a transaction table with Money in / Money out filters and search, JSON and CSV downloads, Copy JSON | B |
| — | Responsive layout, checked at 390 px with no sideways scroll | B |
| Dockerfile and docker-compose | Same. The container runs as a non-root user on `:8086` | A |
