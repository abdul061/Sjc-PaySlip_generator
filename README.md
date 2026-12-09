# Staff PDF Mailer (`com.example.dbaseproject`)

Reads staff records directly from dBase (`.dbf`) files, generates formatted payslip PDFs (with Indian Rupee formatting, optional encryption, optional employee photos, and YTD cache), and dispatches them via Gmail SMTP with bulk throttling (`300ms` delay between emails).

## Tech Stack
- Java 17, Spring Boot 3.2.2
- `spring-boot-starter-web`, `spring-boot-starter-mail`, `spring-boot-starter-jdbc`
- `com.github.albfernandez:javadbf:1.14.1` (DBF file reader with configurable charset)
- `com.github.librepdf:openpdf:1.3.39` + `org.bouncycastle:bcprov-jdk18on:1.77` (PDF generation & optional encryption)
- Vanilla HTML/CSS/JS frontend at `src/main/resources/static/index.html`

## Running
```bash
mvn spring-boot:run
```
Open `http://localhost:8080`.

## Configuration

All properties are configured in `src/main/resources/application.properties`:

| Property | Default Value | Description |
|---|---|---|
| `server.port` | `8080` | HTTP port for the Spring Boot server |
| `dbf.dir` | `/home/abdul/Projects/DBASE/src/main/resources/dbf` | Folder containing `.dbf` files |
| `dbf.charset` | `GBK` | Character encoding used to read `.dbf` files (e.g., `GBK`, `UTF-8`) |
| `dbf.table` | `STAFF` | `.dbf` filename without `.dbf` extension |
| `spring.mail.host` | `smtp.gmail.com` | SMTP server hostname |
| `spring.mail.port` | `587` | SMTP server port |
| `spring.mail.username` | `yourmail@gmail.com` | Gmail sender address |
| `spring.mail.password` | `YOUR_APP_PASSWORD_HERE` | Gmail App Password (not normal account password) |
| `spring.mail.properties.mail.smtp.auth` | `true` | Enable SMTP authentication |
| `spring.mail.properties.mail.smtp.starttls.enable` | `true` | Enable STARTTLS |
| `spring.mail.properties.mail.smtp.starttls.required` | `true` | Require STARTTLS |
| `payslip.college.name` | `Your College Name` | College title printed on payslips and dashboard top bar |
| `staff.teaching.departments` | `Science,Maths,English,Commerce` | Comma-separated teaching department names (case-insensitive) |
| `payslip.earnings.columns` | `BASIC,HRA,DA,ALLOW` | Comma-separated DBF column tokens for the Earnings section |
| `payslip.deductions.columns` | `PF,TAX,OTHER` | Comma-separated DBF column tokens for the Deductions section |
| `payslip.photo.dir` | *(empty)* | Folder containing `EMP-<id>.jpg`/`.png` employee photos; disabled when empty |
| `payslip.ytd.cache.file` | `ytd-cache.json` | JSON file caching per-employee yearly net pay totals |
| `payslip.email.template.file` | `email-template.txt` | Local file storing the email body template (`{name}`, `{month}`, `{college}`) |
| `payslip.paid.status.file` | `paid-status.json` | JSON file storing monthly per-department paid status |
| `payslip.pdf.password.mode` | `off` | Optional PDF password mode: `off`, `last4phone`, or `dob` (`yyyyMMdd`) |
| `app.admin.name` | `admin` | Admin name recorded in send-history audit logs |
| `app.admin.password` | `changeme` | Password required in `X-Admin-Password` header for protected `POST` routes |
| `app.version` | `1.0.0` | Application version reported by `GET /api/health` |

## REST Endpoints

- `GET /api/config` — College name, teaching departments, and PDF password mode
- `GET /api/health` — DBF directory, SMTP connectivity, payslip template, and version status
- `GET /api/config/email-template` — Read current email body template
- `POST /api/config/email-template` — Save email body template *(requires `X-Admin-Password`)*
- `GET /api/staff` — List all staff records from the configured DBF file
- `GET /api/staff/columns` — List actual DBF column names
- `GET /api/staff/departments` — List distinct department names
- `GET /api/staff/department/{dept}` — Filter staff by department
- `GET /api/staff/teaching` — List teaching staff
- `GET /api/staff/non-teaching` — List non-teaching staff
- `GET /api/staff/{id}` — Fetch single staff record
- `GET /api/staff/{id}/pdf?monthYear=...` — Preview/download single payslip PDF
- `POST /api/staff/{id}/send-pdf` — Send single payslip email *(requires `X-Admin-Password`)*
- `POST /api/staff/send-payslip-bulk` — Start async bulk payslip job *(requires `X-Admin-Password`)*
- `GET /api/staff/job/{id}/status` — Poll async job progress and failures
- `POST /api/staff/payslips/zip` — Download ZIP of up to 200 payslip PDFs *(requires `X-Admin-Password`)*
- `GET /api/staff/send-history` — View last 50 bulk send audit entries
- `GET /api/staff/paid-status?monthYear=...` — View monthly department paid status
- `POST /api/staff/mark-paid` — Mark departments paid/unpaid for a month *(requires `X-Admin-Password`)*
- `POST /api/staff/send-pdf-all`, `POST /api/generate-pdfs` — Legacy synchronous bulk send endpoints *(requires `X-Admin-Password`)*
# Sjc-PaySlip_generator
