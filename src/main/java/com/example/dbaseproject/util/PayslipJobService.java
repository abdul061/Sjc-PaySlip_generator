package com.example.dbaseproject.util;

import com.example.dbaseproject.email.EmailService;
import com.example.dbaseproject.pdf.StaffPdfService;
import com.example.dbaseproject.service.PaidStatusService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PayslipJobService {

    private static final Logger logger = LoggerFactory.getLogger(PayslipJobService.class);
    private static final long BULK_EMAIL_DELAY_MS = 300L;

    private final ConcurrentHashMap<String, JobStatus> jobs = new ConcurrentHashMap<>();
    private final StaffPdfService pdfService;
    private final EmailService emailService;
    private final SendHistory sendHistory;
    private final PaidStatusService paidStatusService;

    public PayslipJobService(StaffPdfService pdfService,
                             EmailService emailService,
                             SendHistory sendHistory,
                             PaidStatusService paidStatusService) {
        this.pdfService = pdfService;
        this.emailService = emailService;
        this.sendHistory = sendHistory;
        this.paidStatusService = paidStatusService;
    }

    public String createJob(int total) {
        String jobId = UUID.randomUUID().toString();
        jobs.put(jobId, new JobStatus(total));
        return jobId;
    }

    public JobStatus getJob(String jobId) {
        return jobs.get(jobId);
    }

    @Async
    public void processBulkPayslipJob(String jobId, List<Map<String, String>> staffList, String monthYear) {
        processBulkPayslipJob(jobId, staffList, monthYear, List.of(), "admin", "unknown");
    }

    @Async
    public void processBulkPayslipJob(String jobId,
                                      List<Map<String, String>> staffList,
                                      String monthYear,
                                      List<String> departments) {
        processBulkPayslipJob(jobId, staffList, monthYear, departments, "admin", "unknown");
    }

    @Async
    public void processBulkPayslipJob(String jobId,
                                      List<Map<String, String>> staffList,
                                      String monthYear,
                                      List<String> departments,
                                      String sentBy,
                                      String clientIp) {
        JobStatus status = jobs.get(jobId);
        if (status == null) {
            return;
        }

        Set<String> sentDepartments = new LinkedHashSet<>();
        try {
            for (int i = 0; i < staffList.size(); i++) {
                Map<String, String> staff = staffList.get(i);
                String name = StaffPdfService.resolveDisplayName(staff, "Staff-" + (i + 1));
                String recipientEmail = StaffPdfService.resolveEmail(staff);

                if (recipientEmail == null || recipientEmail.isBlank()) {
                    status.incrementFailed(name + " — Missing email address");
                } else {
                    try {
                        byte[] pdfBytes = pdfService.generatePayslip(staff, monthYear);
                        String filename = "Payslip_" + name + "_" + monthYear.replace(' ', '_') + ".pdf";
                        String body = emailService.renderTemplate(name, monthYear);
                        emailService.sendEmailWithAttachment(
                                recipientEmail,
                                "Payslip — " + monthYear,
                                body,
                                pdfBytes,
                                filename
                        );
                        status.incrementSent();
                        String dept = StaffPdfService.resolveDepartment(staff);
                        if (dept != null && !dept.isBlank()) {
                            sentDepartments.add(dept.trim());
                        }
                    } catch (Exception e) {
                        logger.error("Failed to send payslip to {} ({}): {}", name, recipientEmail, e.getMessage());
                        status.incrementFailed(recipientEmail + " — " + e.getMessage(), recipientEmail);
                    }
                }

                if (i < staffList.size() - 1) {
                    try {
                        Thread.sleep(BULK_EMAIL_DELAY_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        status.incrementFailed("Bulk job — Interrupted during throttling delay");
                        break;
                    }
                }
            }
        } finally {
            status.markDone();
            if (status.getSent() > 0 && !sentDepartments.isEmpty()) {
                paidStatusService.markPaid(monthYear, List.copyOf(sentDepartments), true, jobId);
            }
            sendHistory.add(new SendHistory.Entry(
                    jobId,
                    Instant.now().toString(),
                    monthYear,
                    departments != null ? List.copyOf(departments) : List.of(),
                    status.getTotal(),
                    status.getSent(),
                    status.getFailed(),
                    status.getFailedEmails(),
                    (sentBy != null && !sentBy.isBlank()) ? sentBy : "admin",
                    (clientIp != null && !clientIp.isBlank()) ? clientIp : "unknown"
            ));
        }
    }
}
