# Statemint

Statemint reads bank statement PDFs. You upload a statement and get back clean data:

- the account holder, email, bank, masked account number, currency and statement period;
- the opening and closing balances;
- every transaction, with its date, description, debit or credit, and running balance.

It also checks that the numbers add up: the opening balance plus credits minus debits should equal the closing balance, and every row's running balance should follow from the one before.

It is one Spring Boot service. It provides a JSON API and serves its own web page from the same port.

**Privacy:** files are read in memory and never written to disk or a database. Responses are sent with `Cache-Control: no-store`. The account number is always masked to its last four digits.

## How it reads a statement

1. **Text extraction** (Apache PDFBox):
   - Text is extracted in reading order.
   - Password-protected PDFs are opened with the password you give.
   - Scanned (image-only) PDFs, files over the page limit, broken files and copy-protected files are rejected with a clear reason.
2. **The built-in reader** works without any API key. It finds:
   - labelled fields ("Customer Name :", "A/c No", "Statement From … To …", "Opening Balance", …);
   - dates in day-first, ISO, `31 Oct 2026` and `Oct 31, 2026` styles;
   - amounts in Indian or Western grouping, `₹` / `Rs.` / `INR` / `$` / `€`, and `Cr` / `Dr` or bracketed negatives.

   It decides whether each row is money in or out from the running balance first, then `Cr`/`Dr` markers, then separate debit/credit columns. Only as a last resort does it use the wording, and in that case it warns you. Narrations that wrap onto a second line are joined. If the opening or closing balance isn't printed, it is worked out from the rows, and a warning says so.
3. **AI mode (optional):**
   - Set `STATEMINT_LLM_API_KEY` and the statement text is also sent to an OpenAI-compatible model (Groq's `llama-3.3-70b-versatile` by default), which returns JSON.
   - The model's answers are validated: bad emails, dates or numbers are dropped.
   - The AI's answer wins for names and labels. The balances printed on the statement win for money, and you get a warning if the AI disagreed.
   - If the AI call fails or returns garbage, the built-in result is used and a warning explains why.

## Run it

```bash
./mvnw spring-boot:run             # http://localhost:8086 (Java 21)
# or
cp .env.example .env               # optionally add an LLM key
docker compose up -d --build --wait
```

No statement handy? Click **Try a sample** on the page. You can also download one from `/api/v1/statements/sample.pdf`, or add `?password=anything` to get a locked copy. The sample is a fictional bank and person.

## API

| Method | Path | |
|---|---|---|
| POST | `/api/v1/statements/parse` (alias `/api/parse-pdf`) | multipart: `file` (PDF, up to 10 MB), optional `password` |
| GET | `/api/v1/statements/sample.pdf?password=` | A fictional statement for trying it out |
| GET | `/api/v1/meta` | Limits and whether AI mode is on |
| GET | `/api/v1/health` | Health check |

```bash
curl -F file=@statement.pdf -F password=secret http://localhost:8086/api/v1/statements/parse
```

```json
{
  "fileName": "statement.pdf", "pages": 1, "encrypted": false, "extractedBy": "rules",
  "fields": { "name": "Priya Sharma", "email": "priya.sharma@example.com", "bankName": "Konkan Cooperative Bank Ltd.",
              "accountNumber": "XXXXXXXX4821", "currency": "INR", "periodFrom": "2026-10-01", "periodTo": "2026-10-31",
              "openingBalance": 45210.50, "closingBalance": 82146.15 },
  "transactions": [ { "date": "2026-10-01", "description": "NEFT CR-ACME TECHNOLOGIES-SALARY OCT", "credit": 92000.00, "balance": 137210.50 } ],
  "reconciliation": { "status": "balanced", "totalCredits": 108481.40, "totalDebits": 71545.75, "expectedClosing": 82146.15,
                      "difference": 0.00, "rowsChecked": 15, "rowsOff": 0 },
  "warnings": [], "textPreview": "…"
}
```

The example is shortened. Errors are `{status, error, message}`:

| Status | `error` codes |
|---|---|
| 400 | `missing_file`, `empty_file`, `not_pdf_extension`, `not_pdf_type`, `not_pdf_content` |
| 413 | `file_too_large` |
| 415 | `unsupported_media_type` |
| 422 | `password_required`, `wrong_password`, `no_text` (scanned), `too_many_pages`, `unreadable_pdf`, `empty_pdf`, `copy_protected` |
| 429 | `too_many_requests` |

## Configuration

| Variable | Default | |
|---|---|---|
| `STATEMINT_LLM_API_KEY` (or `GROQ_API_KEY` / `OPENAI_API_KEY`) | – | Turns on AI mode |
| `STATEMINT_LLM_BASE_URL` | `https://api.groq.com/openai/v1` | Any OpenAI-compatible endpoint |
| `STATEMINT_LLM_MODEL` | `llama-3.3-70b-versatile` | |
| `STATEMINT_LLM_TIMEOUT` | `30` | Seconds |
| `STATEMINT_MAX_PAGES` | `50` | |
| `STATEMINT_RATE` | `30` | Parses per minute per client |
| `PORT` / `STATEMINT_HOST` | `8086` / `127.0.0.1` | Docker sets `0.0.0.0` |

## Feature map

[FEATURES.md](FEATURES.md) maps each feature of the reference PDF reader to where Statemint implements it and how it was tested.

## Tests

`./mvnw test` runs 20 tests:

- unit tests for amounts, dates and the reader, on several statement layouts;
- API tests for the sample, locked PDFs, scanned PDFs, page limits and validation;
- AI-mode tests against a fake OpenAI-compatible server, covering merging, disagreement warnings and fallbacks.

## Stack

Java 21, Spring Boot 4, Apache PDFBox 3. The front end is vanilla HTML/CSS/JS.

## License

MIT
