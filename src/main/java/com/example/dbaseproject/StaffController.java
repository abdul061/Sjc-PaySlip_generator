package com.example.dbaseproject;

import com.example.dbaseproject.dbf.DbfStaffService;
import com.example.dbaseproject.email.EmailService;
import com.example.dbaseproject.pdf.StaffPdfService;
import com.example.dbaseproject.service.PaidStatusService;
import com.example.dbaseproject.util.JobStatus;
import com.example.dbaseproject.util.PayslipJobService;
import com.example.dbaseproject.util.SendHistory;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@RestController
@RequestMapping("/api")
public class StaffController {

    private static final Logger logger = LoggerFactory.getLogger(StaffController.class);
    private static final long BULK_EMAIL_DELAY_MS = 300L;
    private static final int MAX_ZIP_PDFS = 200;
    private static final String DEFAULT_BODY = "Please find your payslip attached.";

    private final DbfStaffService dbfStaffService;
    private final StaffPdfService pdfService;
    private final EmailService emailService;
    private final PayslipJobService payslipJobService;
    private final SendHistory sendHistory;
    private final PaidStatusService paidStatusService;

    @Value("${payslip.college.name:St Josep college of arts and sciene}")
    private String collegeName;

    @Value("${staff.teaching.departments:Science,Maths,English,Commerce}")
    private String teachingDepartmentsRaw;

    @Value("${app.admin.name:admin}")
    private String adminName;

    @Value("${payslip.pdf.password.mode:off}")
    private String pdfPasswordMode;

    @Value("${payslip.photo.dir:}")
    private String photoDir;

    @Value("${app.version:1.0.0}")
    private String appVersion;

    public StaffController(DbfStaffService dbfStaffService,
                           StaffPdfService pdfService,
                           EmailService emailService,
                           PayslipJobService payslipJobService,
                           SendHistory sendHistory,
                           PaidStatusService paidStatusService) {
        this.dbfStaffService = dbfStaffService;
        this.pdfService = pdfService;
        this.emailService = emailService;
        this.payslipJobService = payslipJobService;
        this.sendHistory = sendHistory;
        this.paidStatusService = paidStatusService;
    }

    @GetMapping("/config")
    public Map<String, Object> getAppConfig() {
        return Map.of(
                "collegeName", collegeName,
                "teachingDepartments", parseTeachingDepartmentList(),
                "pdfPasswordMode", pdfPasswordMode != null ? pdfPasswordMode.trim() : "off"
        );
    }

    @GetMapping("/config/email-template")
    public Map<String, String> getEmailTemplate() {
        return Map.of("template", emailService.getTemplate());
    }

    @PostMapping("/config/email-template")
    public ResponseEntity<Map<String, String>> updateEmailTemplate(@RequestBody(required = false) EmailTemplateRequest request) {
        String content = request != null ? request.template() : null;
        if (content == null || content.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("message", "Template content must not be blank."));
        }
        try {
            String saved = emailService.saveTemplate(content);
            return ResponseEntity.ok(Map.of(
                    "message", "Email template saved successfully.",
                    "template", saved
            ));
        } catch (IOException e) {
            logger.error("Failed to save email template: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Failed to save email template: " + e.getMessage()));
        }
    }

    @GetMapping("/health")
    public Map<String, Object> getHealth() {
        Map<String, Object> payslip = new LinkedHashMap<>();
        payslip.put("templateLoaded", emailService.isTemplateLoaded());
        payslip.put("photoDir", (photoDir == null || photoDir.isBlank()) ? null : photoDir.trim());

        Map<String, Object> health = new LinkedHashMap<>();
        health.put("dbfDir", dbfStaffService.getHealthInfo());
        health.put("smtp", emailService.testSmtpConnection());
        health.put("payslip", payslip);
        health.put("version", appVersion);
        return health;
    }

    @GetMapping("/staff")
    public List<Map<String, String>> getAllStaff() {
        return dbfStaffService.readAllStaff();
    }

    @GetMapping("/staff/columns")
    public List<String> getStaffColumns() {
        return dbfStaffService.getColumnNames();
    }

    @GetMapping("/staff/departments")
    public List<String> getDepartments() {
        Map<String, String> distinct = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map<String, String> staff : dbfStaffService.readAllStaff()) {
            String dept = StaffPdfService.resolveDepartment(staff);
            if (dept != null && !dept.isBlank()) {
                distinct.putIfAbsent(dept.trim(), dept.trim());
            }
        }
        return new ArrayList<>(distinct.values());
    }

    @GetMapping("/staff/department/{dept}")
    public List<Map<String, String>> getStaffByDepartment(@PathVariable String dept) {
        String target = dept == null ? "" : dept.trim();
        return dbfStaffService.readAllStaff().stream()
                .filter(staff -> {
                    String rowDept = StaffPdfService.resolveDepartment(staff);
                    return rowDept != null && rowDept.trim().equalsIgnoreCase(target);
                })
                .toList();
    }

    @GetMapping("/staff/teaching")
    public List<Map<String, String>> getTeachingStaff() {
        Set<String> teachingSet = parseTeachingDepartmentSet();
        return dbfStaffService.readAllStaff().stream()
                .filter(staff -> isTeachingDepartment(StaffPdfService.resolveDepartment(staff), teachingSet))
                .toList();
    }

    @GetMapping("/staff/non-teaching")
    public List<Map<String, String>> getNonTeachingStaff() {
        Set<String> teachingSet = parseTeachingDepartmentSet();
        return dbfStaffService.readAllStaff().stream()
                .filter(staff -> !isTeachingDepartment(StaffPdfService.resolveDepartment(staff), teachingSet))
                .toList();
    }

    @GetMapping("/staff/{id}")
    public ResponseEntity<?> getStaffById(@PathVariable String id) {
        Map<String, String> staff = dbfStaffService.getStaffById(id);
        if (staff == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Staff record not found for id: " + id));
        }
        return ResponseEntity.ok(staff);
    }

    @GetMapping("/staff/{id}/pdf")
    public ResponseEntity<?> previewStaffPdf(
            @PathVariable String id,
            @RequestParam(value = "monthYear", required = false) String monthYear) {
        Map<String, String> staff = dbfStaffService.getStaffById(id);
        if (staff == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Staff record not found for id: " + id));
        }

        String name = StaffPdfService.resolveDisplayName(staff, id);
        String period = resolveMonthYear(monthYear);
        try {
            byte[] pdfBytes = pdfService.generatePayslip(staff, period);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_PDF);
            headers.setContentDisposition(ContentDisposition.inline()
                    .filename("Payslip_" + name + "_" + period.replace(' ', '_') + ".pdf", StandardCharsets.UTF_8)
                    .build());
            return new ResponseEntity<>(pdfBytes, headers, HttpStatus.OK);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/staff/{id}/send-pdf")
    public ResponseEntity<Map<String, Object>> sendPdfToStaff(
            @PathVariable String id,
            @RequestBody(required = false) EmailRequest request,
            @RequestParam(value = "emailSubject", required = false) String paramSubject,
            @RequestParam(value = "emailBody", required = false) String paramBody,
            @RequestParam(value = "monthYear", required = false) String paramMonthYear) {

        Map<String, String> staff = dbfStaffService.getStaffById(id);
        if (staff == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Staff record not found for id: " + id));
        }

        String recipientEmail = StaffPdfService.resolveEmail(staff);
        if (recipientEmail == null || recipientEmail.isBlank()) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("message", "No email address found for staff id: " + id));
        }

        String name = StaffPdfService.resolveDisplayName(staff, id);
        String period = resolveMonthYear(request != null ? request.monthYear() : paramMonthYear);
        String subject = resolveValue(request != null ? request.emailSubject() : null, paramSubject, "Payslip — " + period);
        String body = resolveValue(
                request != null ? request.emailBody() : null,
                paramBody,
                emailService.renderTemplate(name, period)
        );

        try {
            byte[] pdfBytes = pdfService.generatePayslip(staff, period);
            emailService.sendEmailWithAttachment(
                    recipientEmail,
                    subject,
                    body,
                    pdfBytes,
                    "Payslip_" + name + "_" + period.replace(' ', '_') + ".pdf"
            );
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("message", "Payslip generated and sent to " + recipientEmail);
            response.put("id", id);
            response.put("name", name);
            response.put("email", recipientEmail);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("Failed to send payslip email to {} ({}): {}", name, recipientEmail, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of(
                            "message", "Failed to send email to " + recipientEmail + ": " + e.getMessage(),
                            "id", id,
                            "email", recipientEmail
                    ));
        }
    }

    @PostMapping("/staff/send-payslip-bulk")
    public ResponseEntity<Map<String, Object>> sendPayslipBulk(
            @RequestBody(required = false) BulkPayslipRequest request,
            @RequestParam(value = "monthYear", required = false) String paramMonthYear,
            HttpServletRequest httpRequest) {

        List<Map<String, String>> allStaff = dbfStaffService.readAllStaff();
        List<Map<String, String>> targets = filterBulkTargets(allStaff, request);

        if (targets.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "No matching staff records found."));
        }

        String monthYear = resolveMonthYear(
                paramMonthYear != null && !paramMonthYear.isBlank()
                        ? paramMonthYear
                        : (request != null ? request.monthYear() : null)
        );
        List<String> deptSummary = (request != null && request.departments() != null && !request.departments().isEmpty())
                ? request.departments()
                : List.of("ALL STAFF");
        String clientIp = resolveClientIp(httpRequest);
        String jobId = payslipJobService.createJob(targets.size());
        payslipJobService.processBulkPayslipJob(jobId, targets, monthYear, deptSummary, adminName, clientIp);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jobId", jobId);
        response.put("total", targets.size());
        response.put("monthYear", monthYear);
        response.put("message", "Started bulk payslip job for " + targets.size() + " staff.");
        return ResponseEntity.accepted().body(response);
    }

    @GetMapping("/staff/send-history")
    public List<SendHistory.Entry> getSendHistory() {
        return sendHistory.list();
    }

    @GetMapping("/staff/paid-status")
    public Map<String, PaidStatusService.DeptPaidStatus> getPaidStatus(
            @RequestParam(value = "monthYear", required = false) String monthYear) {
        return paidStatusService.getPaidStatusForMonth(resolveMonthYear(monthYear));
    }

    @PostMapping("/staff/mark-paid")
    public ResponseEntity<Map<String, Object>> markDepartmentPaid(
            @RequestBody(required = false) MarkPaidRequest request) {
        if (request == null || request.departments() == null || request.departments().isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("message", "At least one department is required."));
        }
        String period = resolveMonthYear(request.monthYear());
        boolean paid = request.paid() == null || request.paid();
        Map<String, PaidStatusService.DeptPaidStatus> updated =
                paidStatusService.markPaid(period, request.departments(), paid, "manual");

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("monthYear", period);
        response.put("monthKey", paidStatusService.toMonthKey(period));
        response.put("paid", paid);
        response.put("status", updated);
        response.put("message", "Updated paid status for " + String.join(", ", request.departments()) + " (" + period + ").");
        return ResponseEntity.ok(response);
    }

    @GetMapping("/staff/job/{id}/status")
    public ResponseEntity<?> getBulkJobStatus(@PathVariable String id) {
        JobStatus status = payslipJobService.getJob(id);
        if (status == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "Job not found: " + id));
        }
        return ResponseEntity.ok(status);
    }

    @PostMapping("/staff/payslips/zip")
    public ResponseEntity<?> downloadPayslipsZip(
            @RequestBody(required = false) BulkPayslipRequest request,
            @RequestParam(value = "monthYear", required = false) String paramMonthYear) {

        List<Map<String, String>> allStaff = dbfStaffService.readAllStaff();
        List<Map<String, String>> targets = filterBulkTargets(allStaff, request);

        if (targets.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "No matching staff records found."));
        }
        if (targets.size() > MAX_ZIP_PDFS) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                    .body(Map.of("message", "Requested " + targets.size()
                            + " payslips, which exceeds the maximum limit of " + MAX_ZIP_PDFS + " PDFs per ZIP."));
        }

        String monthYear = resolveMonthYear(
                paramMonthYear != null && !paramMonthYear.isBlank()
                        ? paramMonthYear
                        : (request != null ? request.monthYear() : null)
        );
        String safePeriod = sanitizeZipSegment(monthYear.replace(' ', '_'));

        ByteArrayOutputStream zipBuffer = new ByteArrayOutputStream();
        Set<String> usedNames = new HashSet<>();
        try (ZipOutputStream zos = new ZipOutputStream(zipBuffer, StandardCharsets.UTF_8)) {
            for (int i = 0; i < targets.size(); i++) {
                Map<String, String> staff = targets.get(i);
                String id = StaffPdfService.resolveStaffId(staff);
                String name = StaffPdfService.resolveDisplayName(staff, "Staff-" + (i + 1));
                String baseFilename = String.format(
                        "EMP-%s_%s_%s",
                        sanitizeZipSegment(id != null ? id : String.valueOf(i + 1)),
                        sanitizeZipSegment(name.replace(' ', '_')),
                        safePeriod
                );
                String filename = uniqueZipEntryName(baseFilename, usedNames);
                byte[] pdfBytes = pdfService.generatePayslip(staff, monthYear);
                zos.putNextEntry(new ZipEntry(filename));
                zos.write(pdfBytes);
                zos.closeEntry();
            }
            zos.finish();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("message", e.getMessage()));
        } catch (IOException e) {
            logger.error("Failed building payslips ZIP: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("message", "Failed to generate ZIP archive: " + e.getMessage()));
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/zip"));
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("Payslips_" + safePeriod + ".zip", StandardCharsets.UTF_8)
                .build());
        return new ResponseEntity<>(zipBuffer.toByteArray(), headers, HttpStatus.OK);
    }

    @PostMapping({"/staff/send-pdf-all", "/generate-pdfs"})
    public ResponseEntity<Map<String, Object>> generatePdfsForAllStaff(
            @RequestBody(required = false) EmailRequest request,
            @RequestParam(value = "emailSubject", required = false) String paramSubject,
            @RequestParam(value = "emailBody", required = false) String paramBody,
            @RequestParam(value = "monthYear", required = false) String paramMonthYear) {

        List<Map<String, String>> staffList = dbfStaffService.readAllStaff();
        if (staffList.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("message", "No staff records found in the DBF database."));
        }

        String period = resolveMonthYear(request != null ? request.monthYear() : paramMonthYear);
        String subject = resolveValue(request != null ? request.emailSubject() : null, paramSubject, "Payslip — " + period);
        String body = resolveValue(request != null ? request.emailBody() : null, paramBody, DEFAULT_BODY);

        int sent = 0;
        int skipped = 0;
        int failed = 0;
        List<String> errors = new ArrayList<>();

        for (int i = 0; i < staffList.size(); i++) {
            Map<String, String> staff = staffList.get(i);
            String name = StaffPdfService.resolveDisplayName(staff, "Row-" + (i + 1));
            String recipientEmail = StaffPdfService.resolveEmail(staff);

            if (recipientEmail == null || recipientEmail.isBlank()) {
                skipped++;
                logger.warn("Skipping staff {} because no email address was found", name);
                continue;
            }

            try {
                byte[] pdfBytes = pdfService.generatePayslip(staff, period);
                emailService.sendEmailWithAttachment(
                        recipientEmail,
                        subject,
                        body,
                        pdfBytes,
                        "Payslip_" + name + "_" + period.replace(' ', '_') + ".pdf"
                );
                sent++;
            } catch (Exception e) {
                failed++;
                String errorDetail = recipientEmail + " \u2014 " + e.getMessage();
                errors.add(errorDetail);
                logger.error("Failed to send email to {}: {}", errorDetail, e.getMessage());
            }

            if (i < staffList.size() - 1) {
                try {
                    Thread.sleep(BULK_EMAIL_DELAY_MS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    errors.add("Bulk send interrupted before completing all records.");
                    break;
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", staffList.size());
        result.put("sent", sent);
        result.put("skipped", skipped);
        result.put("failed", failed);
        result.put("errors", errors);
        result.put("message", String.format(
                "Processed %d staff records: %d sent, %d skipped (no email), %d failed.",
                staffList.size(), sent, skipped, failed));

        HttpStatus status = (sent == 0 && failed > 0) ? HttpStatus.BAD_GATEWAY : HttpStatus.OK;
        return ResponseEntity.status(status).body(result);
    }

    private List<Map<String, String>> filterBulkTargets(List<Map<String, String>> allStaff, BulkPayslipRequest request) {
        if (request == null) {
            return allStaff;
        }
        Set<String> deptFilter = request.departments() == null ? Set.of() : request.departments().stream()
                .filter(d -> d != null && !d.isBlank())
                .map(d -> d.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        Set<String> idFilter = request.ids() == null ? Set.of() : request.ids().stream()
                .filter(id -> id != null && !id.isBlank())
                .map(String::trim)
                .collect(Collectors.toSet());

        Set<String> emailFilter = request.emails() == null ? Set.of() : request.emails().stream()
                .filter(em -> em != null && !em.isBlank())
                .map(em -> em.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        return allStaff.stream()
                .filter(staff -> {
                    if (!deptFilter.isEmpty()) {
                        String rowDept = StaffPdfService.resolveDepartment(staff);
                        if (rowDept == null || !deptFilter.contains(rowDept.trim().toLowerCase(Locale.ROOT))) {
                            return false;
                        }
                    }
                    if (!idFilter.isEmpty()) {
                        String rowId = StaffPdfService.resolveStaffId(staff);
                        if (rowId == null || !idFilter.contains(rowId.trim())) {
                            return false;
                        }
                    }
                    if (!emailFilter.isEmpty()) {
                        String rowEmail = StaffPdfService.resolveEmail(staff);
                        if (rowEmail == null || !emailFilter.contains(rowEmail.trim().toLowerCase(Locale.ROOT))) {
                            return false;
                        }
                    }
                    return true;
                })
                .toList();
    }

    private List<String> parseTeachingDepartmentList() {
        if (teachingDepartmentsRaw == null || teachingDepartmentsRaw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(teachingDepartmentsRaw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private Set<String> parseTeachingDepartmentSet() {
        return parseTeachingDepartmentList().stream()
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }

    private boolean isTeachingDepartment(String dept, Set<String> teachingSet) {
        return dept != null && !dept.isBlank() && teachingSet.contains(dept.trim().toLowerCase(Locale.ROOT));
    }

    private String resolveMonthYear(String monthYear) {
        return (monthYear != null && !monthYear.isBlank())
                ? monthYear.trim()
                : StaffPdfService.currentMonthYear();
    }

    private String resolveValue(String bodyValue, String paramValue, String defaultValue) {
        if (bodyValue != null && !bodyValue.isBlank()) {
            return bodyValue;
        }
        if (paramValue != null && !paramValue.isBlank()) {
            return paramValue;
        }
        return defaultValue;
    }

    private String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }

    private String sanitizeZipSegment(String raw) {
        if (raw == null || raw.isBlank()) {
            return "UNKNOWN";
        }
        return raw.replaceAll("[\\\\/:*?\"<>|\\r\\n]", "_").trim();
    }

    private String uniqueZipEntryName(String baseFilename, Set<String> usedNames) {
        String candidate = baseFilename + ".pdf";
        int suffix = 2;
        while (!usedNames.add(candidate.toLowerCase(Locale.ROOT))) {
            candidate = baseFilename + "_" + suffix + ".pdf";
            suffix++;
        }
        return candidate;
    }

    public record EmailRequest(String emailSubject, String emailBody, String monthYear) {
    }

    public record BulkPayslipRequest(List<String> departments, List<String> ids, List<String> emails, String monthYear) {
    }

    public record EmailTemplateRequest(String template) {
    }

    public record MarkPaidRequest(String monthYear, List<String> departments, Boolean paid) {
    }
}
