package com.example.dbaseproject.pdf;

import com.example.dbaseproject.util.CurrencyUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.lowagie.text.BadElementException;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.FontSelector;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.LineSeparator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class StaffPdfService {

    private static final Logger logger = LoggerFactory.getLogger(StaffPdfService.class);
    private static final String MISSING_VALUE = "\u2014";
    private static final DateTimeFormatter MONTH_YEAR_FMT = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_MONTH_FMT = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH);
    private static final List<DateTimeFormatter> PERIOD_PARSERS = List.of(
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("yyyy-MM", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MM/yyyy", Locale.ENGLISH)
    );

    private static final List<String> DEFAULT_EARNINGS_COLUMNS = List.of("BASIC", "HRA", "DA", "ALLOW");
    private static final List<String> DEFAULT_DEDUCTIONS_COLUMNS = List.of("PF", "TAX", "OTHER");

    private static final Map<String, List<String>> COLUMN_ALIASES = Map.of(
            "BASIC", List.of("BASIC", "BASICPAY", "BASIC_SAL", "BASIC_PAY"),
            "HRA", List.of("HRA", "HOUSE_RENT", "HRA_AMT"),
            "DA", List.of("DA", "DEARNESS", "DEARNESS_ALLOWANCE"),
            "ALLOW", List.of("ALLOW", "ALLOWANCES", "ALLOWANCE", "OTHER_ALLOW", "SPL_ALLOW"),
            "PF", List.of("PF", "PROVIDENT_FUND", "EPF"),
            "TAX", List.of("TAX", "TDS", "INCOME_TAX", "PTAX"),
            "OTHER", List.of("OTHER", "OTHER_DED", "OTHER_DEDUCTIONS", "DEDUCTIONS", "DEDUCTION")
    );

    private static final Map<String, String> DISPLAY_LABELS = Map.of(
            "BASIC", "Basic",
            "HRA", "HRA",
            "DA", "DA",
            "ALLOW", "Allowances",
            "PF", "PF",
            "TAX", "Tax",
            "OTHER", "Other Deductions"
    );

    private static final List<String> LATIN_RUPEE_FONT_CANDIDATES = List.of(
            "/usr/share/fonts/TTF/DejaVuSans.ttf",
            "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
            "/usr/share/fonts/noto/NotoSans-Regular.ttf",
            "C:/Windows/Fonts/arial.ttf"
    );

    private static final List<String> CJK_FONT_CANDIDATES = List.of(
            "/usr/share/fonts/droid/DroidSansFallbackFull.ttf",
            "/usr/share/fonts/noto-cjk/NotoSansCJK-Regular.ttc,0",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc,0",
            "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc,0",
            "C:/Windows/Fonts/msyh.ttc,0",
            "C:/Windows/Fonts/simsun.ttc,0"
    );

    private static final String[] ID_KEYS = {"ID", "STAFF_ID", "EMP_ID", "EMP_NO", "CODE"};
    private static final String[] NAME_KEYS = {"NAME", "FULL_NAME", "STAFF_NAME", "EMP_NAME", "CN_NAME"};
    private static final String[] DEPT_KEYS = {"DEPT", "DEPARTMENT", "DEPT_NAME"};
    private static final String[] DESIGNATION_KEYS = {"DESIGNATION", "POSITION", "ROLE", "TITLE"};
    private static final String[] EMAIL_KEYS = {"EMAIL", "EMAIL_ADDRESS", "E_MAIL", "MAIL", "MAIL_ADDR"};
    private static final String[] NET_PAY_KEYS = {"NET_PAY", "NETPAY", "NET_SAL", "SALARY", "GROSS"};
    private static final String[] PAID_DAY_KEYS = {"PAID_DAYS", "DAYS_WORKED", "DAYS_WORKE"};
    private static final String[] WORKING_DAY_KEYS = {"WORKING_DAYS", "WORKING_DA"};
    private static final String[] DAY_KEYS = {"PAID_DAYS", "DAYS_WORKED", "DAYS_WORKE", "WORKING_DAYS", "WORKING_DA"};
    private static final String[] PHONE_KEYS = {"PHONE", "PHONE_NO", "MOBILE", "MOBILE_NO", "CONTACT"};
    private static final String[] DOB_KEYS = {"DOB", "DATE_OF_BI", "DATE_OF_BIRTH", "BIRTH_DATE", "BIRTHDAY"};
    private static final List<DateTimeFormatter> DOB_PARSERS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyyMMdd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("MM/dd/yyyy")
    );

    @Value("${payslip.college.name:St Josep college of arts and sciene}")
    private String collegeName;

    @Value("${payslip.earnings.columns:BASIC,HRA,DA,ALLOW}")
    private String earningsColumnsRaw;

    @Value("${payslip.deductions.columns:PF,TAX,OTHER}")
    private String deductionsColumnsRaw;

    @Value("${payslip.photo.dir:}")
    private String photoDir;

    @Value("${payslip.ytd.cache.file:ytd-cache.json}")
    private String ytdCacheFile;

    @Value("${payslip.pdf.password.mode:off}")
    private String pdfPasswordMode;

    private final ObjectMapper objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final Object ytdLock = new Object();

    public byte[] generatePayslip(Map<String, ?> staff, String monthYear) {
        String effectivePeriod = (monthYear != null && !monthYear.isBlank())
                ? monthYear.trim()
                : currentMonthYear();
        YearMonth periodYm = parsePeriod(effectivePeriod);
        String empId = resolveStaffId(staff);
        String payslipRef = String.format("PAY/%04d/%02d/EMP-%s",
                periodYm.getYear(),
                periodYm.getMonthValue(),
                (empId != null && !empId.isBlank()) ? empId : "UNKNOWN");

        String pdfPassword = resolvePdfPassword(staff);
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 44, 44, 42, 42);
        BigDecimal netPay = BigDecimal.ZERO;

        try {
            PdfWriter writer = PdfWriter.getInstance(document, outputStream);
            if (pdfPassword != null) {
                byte[] pwdBytes = pdfPassword.getBytes(StandardCharsets.UTF_8);
                writer.setEncryption(
                        pwdBytes,
                        pwdBytes,
                        PdfWriter.ALLOW_PRINTING | PdfWriter.ALLOW_COPY,
                        PdfWriter.STANDARD_ENCRYPTION_128
                );
            }
            String staffName = resolveDisplayName(staff, "");
            document.addTitle("Payslip — " + effectivePeriod + (staffName.isBlank() ? "" : " — " + staffName));
            document.open();

            BaseFont latinBaseFont = resolveFirstFont(LATIN_RUPEE_FONT_CANDIDATES);
            BaseFont cjkBaseFont = resolveFirstFont(CJK_FONT_CANDIDATES);
            Color ink = new Color(30, 41, 59);
            Color muted = new Color(100, 116, 139);
            Color border = new Color(203, 213, 225);
            Color headerBg = new Color(241, 245, 249);
            Color accentBg = new Color(239, 246, 255);

            FontStyle collegeStyle = new FontStyle(latinBaseFont, cjkBaseFont, 18f, Font.BOLD, ink);
            FontStyle periodStyle = new FontStyle(latinBaseFont, cjkBaseFont, 12f, Font.BOLD, new Color(37, 99, 235));
            FontStyle refStyle = new FontStyle(latinBaseFont, cjkBaseFont, 8f, Font.NORMAL, muted);
            FontStyle sectionStyle = new FontStyle(latinBaseFont, cjkBaseFont, 10.5f, Font.BOLD, ink);
            FontStyle labelStyle = new FontStyle(latinBaseFont, cjkBaseFont, 9.5f, Font.BOLD, ink);
            FontStyle valueStyle = new FontStyle(latinBaseFont, cjkBaseFont, 9.5f, Font.NORMAL, ink);
            FontStyle smallNoteStyle = new FontStyle(latinBaseFont, cjkBaseFont, 9f, Font.NORMAL, muted);
            FontStyle netPayStyle = new FontStyle(latinBaseFont, cjkBaseFont, 13f, Font.BOLD, ink);
            FontStyle footerStyle = new FontStyle(latinBaseFont, cjkBaseFont, 8.5f, Font.ITALIC, muted);
            FontStyle sigStyle = new FontStyle(latinBaseFont, cjkBaseFont, 9.5f, Font.NORMAL, ink);

            // 1. Header Block (centered title + top-right reference & optional 30x35mm photo)
            PdfPTable headerTable = new PdfPTable(new float[]{1.1f, 2.4f, 1.1f});
            headerTable.setWidthPercentage(100f);
            headerTable.setSpacingAfter(6f);

            PdfPCell leftSpacer = new PdfPCell(new Phrase(""));
            leftSpacer.setBorder(Rectangle.NO_BORDER);
            headerTable.addCell(leftSpacer);

            PdfPCell centerHeader = new PdfPCell();
            centerHeader.setBorder(Rectangle.NO_BORDER);
            centerHeader.setVerticalAlignment(Element.ALIGN_MIDDLE);
            Paragraph collegePara = new Paragraph(buildPhrase(
                    collegeName != null && !collegeName.isBlank() ? collegeName : "St Josep college of arts and sciene",
                    collegeStyle));
            collegePara.setAlignment(Element.ALIGN_CENTER);
            collegePara.setSpacingAfter(4f);
            centerHeader.addElement(collegePara);

            Paragraph periodPara = new Paragraph(buildPhrase("PAYSLIP \u2014 " + effectivePeriod, periodStyle));
            periodPara.setAlignment(Element.ALIGN_CENTER);
            centerHeader.addElement(periodPara);
            headerTable.addCell(centerHeader);

            PdfPCell rightHeader = new PdfPCell();
            rightHeader.setBorder(Rectangle.NO_BORDER);
            rightHeader.setVerticalAlignment(Element.ALIGN_TOP);
            Paragraph refPara = new Paragraph(buildPhrase(payslipRef, refStyle));
            refPara.setAlignment(Element.ALIGN_RIGHT);
            refPara.setSpacingAfter(4f);
            rightHeader.addElement(refPara);

            Image photo = loadEmployeePhoto(empId);
            if (photo != null) {
                photo.scaleToFit(mmToPt(30f), mmToPt(35f));
                photo.setAlignment(Element.ALIGN_RIGHT);
                rightHeader.addElement(photo);
            }
            headerTable.addCell(rightHeader);
            document.add(headerTable);

            LineSeparator rule = new LineSeparator(1f, 100f, border, Element.ALIGN_CENTER, -2f);
            document.add(new Chunk(rule));
            document.add(Chunk.NEWLINE);

            // 2. Employee Info Block (2-column table)
            Set<String> consumedKeys = new HashSet<>();
            addAllUpper(consumedKeys, ID_KEYS);
            addAllUpper(consumedKeys, NAME_KEYS);
            addAllUpper(consumedKeys, DEPT_KEYS);
            addAllUpper(consumedKeys, DESIGNATION_KEYS);
            addAllUpper(consumedKeys, EMAIL_KEYS);
            addAllUpper(consumedKeys, NET_PAY_KEYS);
            addAllUpper(consumedKeys, DAY_KEYS);

            PdfPTable infoTable = new PdfPTable(new float[]{1.2f, 2.8f});
            infoTable.setWidthPercentage(100f);
            infoTable.setSpacingBefore(6f);
            infoTable.setSpacingAfter(8f);

            addInfoRow(infoTable, "Employee ID", orDash(empId), labelStyle, valueStyle, headerBg, border);
            addInfoRow(infoTable, "Name", orDash(getVal(staff, NAME_KEYS)), labelStyle, valueStyle, headerBg, border);
            addInfoRow(infoTable, "Department", orDash(getVal(staff, DEPT_KEYS)), labelStyle, valueStyle, headerBg, border);
            addInfoRow(infoTable, "Designation", orDash(getVal(staff, DESIGNATION_KEYS)), labelStyle, valueStyle, headerBg, border);
            addInfoRow(infoTable, "Email", orDash(getVal(staff, EMAIL_KEYS)), labelStyle, valueStyle, headerBg, border);
            document.add(infoTable);

            // 2b. Optional Paid Days / Working Days line
            String paidDays = getVal(staff, PAID_DAY_KEYS);
            String workingDays = getVal(staff, WORKING_DAY_KEYS);
            if (paidDays != null || workingDays != null) {
                String daysText = buildDaysLine(paidDays, workingDays);
                Paragraph daysPara = new Paragraph(buildPhrase(daysText, smallNoteStyle));
                daysPara.setSpacingAfter(10f);
                document.add(daysPara);
            }

            // 3. Configurable Earnings & Deductions Table (2 side-by-side columns)
            List<String> earningsCols = resolveConfiguredColumns(earningsColumnsRaw, DEFAULT_EARNINGS_COLUMNS);
            List<String> deductionsCols = resolveConfiguredColumns(deductionsColumnsRaw, DEFAULT_DEDUCTIONS_COLUMNS);

            List<PayLine> earningLines = buildPayLines(staff, earningsCols, consumedKeys);
            List<PayLine> deductionLines = buildPayLines(staff, deductionsCols, consumedKeys);

            String explicitNetOrSalary = getVal(staff, NET_PAY_KEYS);
            boolean anyEarningsFound = earningLines.stream().anyMatch(l -> CurrencyUtil.parseAmount(l.rawValue()) != null);
            if (!anyEarningsFound && explicitNetOrSalary != null && !earningLines.isEmpty()) {
                PayLine first = earningLines.get(0);
                earningLines.set(0, new PayLine(first.label(), explicitNetOrSalary));
            }

            BigDecimal earningsSum = sumLines(earningLines);
            BigDecimal deductionsSum = sumLines(deductionLines);
            BigDecimal explicitNet = CurrencyUtil.parseAmount(getVal(staff, "NET_PAY", "NETPAY", "NET_SAL"));
            if (explicitNet != null) {
                netPay = explicitNet;
            } else if (anyEarningsFound) {
                netPay = earningsSum.subtract(deductionsSum);
            } else {
                BigDecimal fallbackSalary = CurrencyUtil.parseAmount(explicitNetOrSalary);
                netPay = fallbackSalary != null ? fallbackSalary.subtract(deductionsSum) : BigDecimal.ZERO;
            }

            PdfPTable payTable = new PdfPTable(new float[]{1.4f, 1.0f, 1.4f, 1.0f});
            payTable.setWidthPercentage(100f);
            payTable.setSpacingBefore(4f);
            payTable.setSpacingAfter(14f);

            PdfPCell earnHdr = createStyledCell("EARNINGS", sectionStyle, headerBg, border, Element.ALIGN_LEFT, 7f);
            earnHdr.setColspan(2);
            payTable.addCell(earnHdr);

            PdfPCell dedHdr = createStyledCell("DEDUCTIONS", sectionStyle, headerBg, border, Element.ALIGN_LEFT, 7f);
            dedHdr.setColspan(2);
            payTable.addCell(dedHdr);

            int rowCount = Math.max(earningLines.size(), deductionLines.size());
            for (int i = 0; i < rowCount; i++) {
                PayLine earn = i < earningLines.size() ? earningLines.get(i) : null;
                PayLine ded = i < deductionLines.size() ? deductionLines.get(i) : null;
                addPayRow(
                        payTable,
                        earn != null ? earn.label() : "",
                        earn != null ? CurrencyUtil.format(earn.rawValue()) : "",
                        ded != null ? ded.label() : "",
                        ded != null ? CurrencyUtil.format(ded.rawValue()) : "",
                        labelStyle,
                        valueStyle,
                        border
                );
            }

            PdfPCell netPayCell = createStyledCell(
                    "NET PAY: " + CurrencyUtil.formatBigDecimal(netPay),
                    netPayStyle,
                    accentBg,
                    border,
                    Element.ALIGN_RIGHT,
                    10f
            );
            netPayCell.setColspan(4);
            payTable.addCell(netPayCell);
            document.add(payTable);

            // Render any additional unmapped DBF columns dynamically by iterating the Map
            Map<String, String> extraFields = collectExtraFields(staff, consumedKeys);
            if (!extraFields.isEmpty()) {
                Paragraph extraTitle = new Paragraph(buildPhrase("Additional Record Details", sectionStyle));
                extraTitle.setSpacingAfter(6f);
                document.add(extraTitle);

                PdfPTable extraTable = new PdfPTable(new float[]{1.2f, 2.8f});
                extraTable.setWidthPercentage(100f);
                extraTable.setSpacingAfter(14f);
                for (Map.Entry<String, String> entry : extraFields.entrySet()) {
                    addInfoRow(extraTable, entry.getKey(), orDash(entry.getValue()), labelStyle, valueStyle, headerBg, border);
                }
                document.add(extraTable);
            }

            // 3b. Best-effort YTD Net Pay line above signature (appears when prior cache entries exist)
            BigDecimal ytdNet = readYtdNetPay(empId, periodYm.getYear());
            if (ytdNet != null) {
                String currentShort = periodYm.format(SHORT_MONTH_FMT);
                Paragraph ytdPara = new Paragraph(buildPhrase(
                        "YTD Net Pay (Apr\u2013" + currentShort + "): " + CurrencyUtil.formatBigDecimal(ytdNet),
                        smallNoteStyle
                ));
                ytdPara.setSpacingBefore(4f);
                ytdPara.setSpacingAfter(4f);
                document.add(ytdPara);
            }

            // 4. Signature Lines
            PdfPTable sigTable = new PdfPTable(new float[]{1f, 1f});
            sigTable.setWidthPercentage(100f);
            sigTable.setSpacingBefore(24f);
            sigTable.setSpacingAfter(20f);

            PdfPCell empSig = new PdfPCell(buildPhrase("__________________________\nEmployee Signature", sigStyle));
            empSig.setBorder(Rectangle.NO_BORDER);
            empSig.setHorizontalAlignment(Element.ALIGN_LEFT);
            sigTable.addCell(empSig);

            PdfPCell authSig = new PdfPCell(buildPhrase("__________________________\nAuthorized Signatory", sigStyle));
            authSig.setBorder(Rectangle.NO_BORDER);
            authSig.setHorizontalAlignment(Element.ALIGN_RIGHT);
            sigTable.addCell(authSig);
            document.add(sigTable);

            // 5. Footer
            LineSeparator footerRule = new LineSeparator(0.5f, 100f, border, Element.ALIGN_CENTER, -2f);
            document.add(new Chunk(footerRule));
            Paragraph footer = new Paragraph(buildPhrase(
                    "This is a system-generated payslip.   |   Generated on: "
                            + LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE),
                    footerStyle
            ));
            footer.setAlignment(Element.ALIGN_CENTER);
            footer.setSpacingBefore(6f);
            document.add(footer);
        } catch (DocumentException e) {
            logger.error("Failed to generate payslip PDF: {}", e.getMessage(), e);
            throw new IllegalStateException("PDF generation failed", e);
        } finally {
            if (document.isOpen()) {
                document.close();
            }
        }

        updateYtdCache(empId, periodYm.getYear(), periodYm.getMonthValue(), netPay);
        return outputStream.toByteArray();
    }

    public ByteArrayOutputStream generateStaffPdf(String staffName, Map<String, String> staffData) {
        byte[] bytes = generatePayslip(staffData, currentMonthYear());
        ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length);
        out.writeBytes(bytes);
        return out;
    }

    public static String currentMonthYear() {
        return YearMonth.now().format(MONTH_YEAR_FMT);
    }

    public static String getVal(Map<String, ?> map, String... keys) {
        if (map == null || map.isEmpty() || keys == null) {
            return null;
        }
        for (String key : keys) {
            if (key == null) {
                continue;
            }
            for (Map.Entry<String, ?> entry : map.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key) && entry.getValue() != null) {
                    String val = entry.getValue().toString().trim();
                    if (!val.isEmpty()) {
                        return val;
                    }
                }
            }
        }
        return null;
    }

    public static String resolveStaffId(Map<String, ?> staff) {
        String id = getVal(staff, ID_KEYS);
        if (id != null) {
            return id;
        }
        if (staff != null && !staff.isEmpty()) {
            Object first = staff.values().iterator().next();
            return first != null ? first.toString().trim() : null;
        }
        return null;
    }

    public static String resolveDisplayName(Map<String, ?> staff, String fallback) {
        String name = getVal(staff, NAME_KEYS);
        if (name != null) {
            return name;
        }
        if (staff != null) {
            for (Object value : staff.values()) {
                if (value != null && !value.toString().trim().isEmpty()) {
                    return value.toString().trim();
                }
            }
        }
        return fallback;
    }

    public static String resolveDepartment(Map<String, ?> staff) {
        return getVal(staff, DEPT_KEYS);
    }

    public static String resolveEmail(Map<String, ?> staff) {
        String email = getVal(staff, EMAIL_KEYS);
        if (email != null) {
            return email;
        }
        if (staff != null) {
            for (Map.Entry<String, ?> entry : staff.entrySet()) {
                if (entry.getKey() != null
                        && entry.getKey().toUpperCase(Locale.ROOT).contains("MAIL")
                        && entry.getValue() != null) {
                    String val = entry.getValue().toString().trim();
                    if (!val.isEmpty()) {
                        return val;
                    }
                }
            }
        }
        return null;
    }

    private List<String> resolveConfiguredColumns(String raw, List<String> defaults) {
        if (raw == null || raw.isBlank()) {
            return defaults;
        }
        List<String> parsed = Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        return parsed.isEmpty() ? defaults : parsed;
    }

    private List<PayLine> buildPayLines(Map<String, ?> staff, List<String> configuredTokens, Set<String> consumedKeys) {
        List<PayLine> lines = new ArrayList<>();
        for (String token : configuredTokens) {
            String upper = token.toUpperCase(Locale.ROOT);
            List<String> candidates = COLUMN_ALIASES.getOrDefault(upper, List.of(token));
            String[] candidateArr = candidates.toArray(String[]::new);
            addAllUpper(consumedKeys, candidateArr);
            consumedKeys.add(upper);
            String label = DISPLAY_LABELS.getOrDefault(upper, token);
            String value = getVal(staff, candidateArr);
            lines.add(new PayLine(label, value));
        }
        return lines;
    }

    private BigDecimal sumLines(List<PayLine> lines) {
        BigDecimal total = BigDecimal.ZERO;
        for (PayLine line : lines) {
            BigDecimal amt = CurrencyUtil.parseAmount(line.rawValue());
            if (amt != null) {
                total = total.add(amt);
            }
        }
        return total;
    }

    private String buildDaysLine(String paidDays, String workingDays) {
        if (paidDays != null && workingDays != null) {
            return "Paid Days: " + paidDays + " / Working Days: " + workingDays;
        }
        return paidDays != null ? "Paid Days: " + paidDays : "Working Days: " + workingDays;
    }

    private Image loadEmployeePhoto(String empId) {
        if (photoDir == null || photoDir.isBlank() || empId == null || empId.isBlank()) {
            return null;
        }
        File dir = new File(photoDir.trim());
        if (!dir.isDirectory()) {
            return null;
        }
        String prefix = "EMP-" + empId.trim();
        File[] matches = dir.listFiles((d, name) -> {
            String lower = name.toLowerCase(Locale.ROOT);
            return lower.equals((prefix + ".jpg").toLowerCase(Locale.ROOT))
                    || lower.equals((prefix + ".jpeg").toLowerCase(Locale.ROOT))
                    || lower.equals((prefix + ".png").toLowerCase(Locale.ROOT));
        });
        if (matches == null || matches.length == 0) {
            return null;
        }
        try {
            return Image.getInstance(matches[0].getAbsolutePath());
        } catch (BadElementException | IOException e) {
            logger.warn("Could not load employee photo {}: {}", matches[0].getAbsolutePath(), e.getMessage());
            return null;
        }
    }

    private BigDecimal readYtdNetPay(String empId, int year) {
        if (ytdCacheFile == null || ytdCacheFile.isBlank() || empId == null || empId.isBlank()) {
            return null;
        }
        File file = new File(ytdCacheFile.trim());
        if (!file.isFile()) {
            return null;
        }
        synchronized (ytdLock) {
            try {
                List<YtdEntry> entries = objectMapper.readValue(file, new TypeReference<>() {
                });
                BigDecimal sum = BigDecimal.ZERO;
                boolean found = false;
                for (YtdEntry entry : entries) {
                    if (entry.empId() != null
                            && entry.empId().equalsIgnoreCase(empId)
                            && entry.year() == year
                            && entry.net() != null) {
                        sum = sum.add(entry.net());
                        found = true;
                    }
                }
                return found ? sum : null;
            } catch (IOException e) {
                logger.warn("Could not read YTD cache {}: {}", file.getPath(), e.getMessage());
                return null;
            }
        }
    }

    private void updateYtdCache(String empId, int year, int month, BigDecimal net) {
        if (ytdCacheFile == null || ytdCacheFile.isBlank() || empId == null || empId.isBlank() || net == null) {
            return;
        }
        File file = new File(ytdCacheFile.trim());
        synchronized (ytdLock) {
            try {
                List<YtdEntry> entries = new ArrayList<>();
                if (file.isFile() && file.length() > 0) {
                    entries = objectMapper.readValue(file, new TypeReference<>() {
                    });
                }
                entries.removeIf(e -> e.empId() != null
                        && e.empId().equalsIgnoreCase(empId)
                        && e.year() == year
                        && e.month() == month);
                entries.add(new YtdEntry(empId, year, month, net));
                if (file.getParentFile() != null) {
                    file.getParentFile().mkdirs();
                }
                objectMapper.writeValue(file, entries);
            } catch (IOException e) {
                logger.warn("Could not update YTD cache {}: {}", file.getPath(), e.getMessage());
            }
        }
    }

    private YearMonth parsePeriod(String period) {
        if (period != null && !period.isBlank()) {
            String trimmed = period.trim();
            for (DateTimeFormatter fmt : PERIOD_PARSERS) {
                try {
                    return YearMonth.parse(trimmed, fmt);
                } catch (DateTimeParseException ignored) {
                }
            }
        }
        return YearMonth.now();
    }

    private String resolvePdfPassword(Map<String, ?> staff) {
        String mode = pdfPasswordMode == null ? "off" : pdfPasswordMode.trim().toLowerCase(Locale.ROOT);
        if (mode.isEmpty() || "off".equals(mode)) {
            return null;
        }
        if ("last4phone".equals(mode)) {
            String rawPhone = getVal(staff, PHONE_KEYS);
            String digits = rawPhone != null ? rawPhone.replaceAll("\\D", "") : "";
            if (digits.length() < 4) {
                throw new IllegalArgumentException("Missing or invalid PHONE number for PDF password");
            }
            return digits.substring(digits.length() - 4);
        }
        if ("dob".equals(mode)) {
            String rawDob = getVal(staff, DOB_KEYS);
            if (rawDob != null) {
                String trimmed = rawDob.trim();
                for (DateTimeFormatter fmt : DOB_PARSERS) {
                    try {
                        LocalDate date = LocalDate.parse(trimmed, fmt);
                        return date.format(DateTimeFormatter.BASIC_ISO_DATE);
                    } catch (DateTimeParseException ignored) {
                    }
                }
            }
            throw new IllegalArgumentException("Missing or invalid DOB for PDF password");
        }
        throw new IllegalStateException("Unsupported payslip.pdf.password.mode: " + pdfPasswordMode);
    }

    private float mmToPt(float mm) {
        return mm * 72f / 25.4f;
    }

    private void addAllUpper(Set<String> target, String... keys) {
        for (String key : keys) {
            if (key != null) {
                target.add(key.toUpperCase(Locale.ROOT));
            }
        }
    }

    private Map<String, String> collectExtraFields(Map<String, ?> staff, Set<String> consumedKeys) {
        Map<String, String> extra = new LinkedHashMap<>();
        if (staff == null) {
            return extra;
        }
        for (Map.Entry<String, ?> entry : staff.entrySet()) {
            String key = entry.getKey();
            if (key == null || consumedKeys.contains(key.toUpperCase(Locale.ROOT))) {
                continue;
            }
            String val = entry.getValue() != null ? entry.getValue().toString().trim() : "";
            if (!val.isEmpty() && CurrencyUtil.isCurrencyColumn(key)) {
                val = CurrencyUtil.format(val);
            }
            extra.put(key, val);
        }
        return extra;
    }

    private void addInfoRow(PdfPTable table, String label, String value,
                            FontStyle labelStyle, FontStyle valueStyle, Color labelBg, Color borderColor) {
        table.addCell(createStyledCell(label, labelStyle, labelBg, borderColor, Element.ALIGN_LEFT, 6f));
        table.addCell(createStyledCell(value, valueStyle, Color.WHITE, borderColor, Element.ALIGN_LEFT, 6f));
    }

    private void addPayRow(PdfPTable table,
                           String earnLabel, String earnAmt,
                           String dedLabel, String dedAmt,
                           FontStyle labelStyle, FontStyle valueStyle, Color borderColor) {
        table.addCell(createStyledCell(earnLabel, labelStyle, Color.WHITE, borderColor, Element.ALIGN_LEFT, 6f));
        table.addCell(createStyledCell(earnAmt, valueStyle, Color.WHITE, borderColor, Element.ALIGN_RIGHT, 6f));
        table.addCell(createStyledCell(dedLabel, labelStyle, Color.WHITE, borderColor, Element.ALIGN_LEFT, 6f));
        table.addCell(createStyledCell(dedAmt, valueStyle, Color.WHITE, borderColor, Element.ALIGN_RIGHT, 6f));
    }

    private PdfPCell createStyledCell(String text, FontStyle style, Color bg, Color borderColor, int align, float padding) {
        PdfPCell cell = new PdfPCell(buildPhrase(text != null ? text : "", style));
        cell.setBackgroundColor(bg);
        cell.setBorderColor(borderColor);
        cell.setHorizontalAlignment(align);
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        cell.setPadding(padding);
        return cell;
    }

    private String orDash(String value) {
        return (value == null || value.isBlank()) ? MISSING_VALUE : value;
    }

    private BaseFont resolveFirstFont(List<String> candidates) {
        for (String candidate : candidates) {
            String filePart = candidate.contains(",") ? candidate.substring(0, candidate.indexOf(',')) : candidate;
            if (new File(filePart).isFile()) {
                try {
                    return BaseFont.createFont(candidate, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
                } catch (DocumentException | IOException e) {
                    logger.debug("Could not load font {}: {}", candidate, e.getMessage());
                }
            }
        }
        return null;
    }

    private Phrase buildPhrase(String text, FontStyle style) {
        FontSelector selector = new FontSelector();
        if (style.latinFont() != null) {
            selector.addFont(new Font(style.latinFont(), style.size(), style.style(), style.color()));
        }
        if (style.cjkFont() != null) {
            selector.addFont(new Font(style.cjkFont(), style.size(), style.style(), style.color()));
        }
        selector.addFont(new Font(Font.HELVETICA, style.size(), style.style(), style.color()));
        return selector.process(text != null ? text : "");
    }

    private record PayLine(String label, String rawValue) {
    }

    private record FontStyle(BaseFont latinFont, BaseFont cjkFont, float size, int style, Color color) {
    }

    public record YtdEntry(String empId, int year, int month, BigDecimal net) {
    }
}
