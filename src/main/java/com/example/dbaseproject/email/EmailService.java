package com.example.dbaseproject.email;

import jakarta.annotation.PostConstruct;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class EmailService {

    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);
    private static final String DEFAULT_TEMPLATE = """
            Dear {name},

            Please find attached your payslip for {month} from {college}.

            Regards,
            {college} Payroll
            """;

    private final JavaMailSender mailSender;
    private final Object templateLock = new Object();

    @Value("${spring.mail.username:}")
    private String fromAddress;

    @Value("${payslip.email.template.file:email-template.txt}")
    private String templateFilePath;

    @Value("${payslip.college.name:St Josep college of arts and sciene}")
    private String collegeName;

    public EmailService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @PostConstruct
    public void initTemplate() {
        ensureTemplateFileExists();
    }

    public void sendEmailWithAttachment(String to,
                                        String subject,
                                        String body,
                                        ByteArrayOutputStream pdfStream,
                                        String attachmentName) throws MessagingException {
        if (pdfStream == null) {
            throw new IllegalArgumentException("PDF attachment stream must not be null");
        }
        sendEmailWithAttachment(to, subject, body, pdfStream.toByteArray(), attachmentName);
    }

    public void sendEmailWithAttachment(String to,
                                        String subject,
                                        String body,
                                        byte[] pdfBytes,
                                        String attachmentName) throws MessagingException {
        if (to == null || to.isBlank()) {
            throw new IllegalArgumentException("Recipient email address must not be blank");
        }

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

        if (fromAddress != null && !fromAddress.isBlank()) {
            helper.setFrom(fromAddress.trim());
        }
        helper.setTo(to.trim());
        helper.setSubject(subject != null && !subject.isBlank() ? subject : "Staff Record");
        helper.setText(body != null ? body : "", false);

        String safeFilename = sanitizeFilename(attachmentName);
        helper.addAttachment(safeFilename, new ByteArrayResource(pdfBytes), "application/pdf");

        mailSender.send(message);
        logger.info("Sent PDF email '{}' to {}", safeFilename, to.trim());
    }

    public String getTemplate() {
        synchronized (templateLock) {
            Path path = resolveTemplatePath();
            if (!Files.isRegularFile(path)) {
                ensureTemplateFileExists();
            }
            try {
                if (Files.isRegularFile(path)) {
                    return Files.readString(path, StandardCharsets.UTF_8);
                }
            } catch (IOException e) {
                logger.warn("Could not read email template {}: {}", path, e.getMessage());
            }
            return DEFAULT_TEMPLATE;
        }
    }

    public String saveTemplate(String content) throws IOException {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Email template must not be blank");
        }
        synchronized (templateLock) {
            Path path = resolveTemplatePath();
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            Files.writeString(path, content, StandardCharsets.UTF_8);
            return content;
        }
    }

    public boolean isTemplateLoaded() {
        synchronized (templateLock) {
            Path path = resolveTemplatePath();
            try {
                return Files.isRegularFile(path) && !Files.readString(path, StandardCharsets.UTF_8).isBlank();
            } catch (IOException e) {
                return false;
            }
        }
    }

    public String renderTemplate(String name, String month) {
        String template = getTemplate();
        String safeName = (name != null && !name.isBlank()) ? name.trim() : "Staff";
        String safeMonth = (month != null && !month.isBlank()) ? month.trim() : "";
        String safeCollege = (collegeName != null && !collegeName.isBlank()) ? collegeName.trim() : "St Josep college of arts and sciene";
        return template
                .replace("{name}", safeName)
                .replace("{month}", safeMonth)
                .replace("{college}", safeCollege);
    }

    public Map<String, Object> testSmtpConnection() {
        Map<String, Object> result = new LinkedHashMap<>();
        if (mailSender instanceof JavaMailSenderImpl impl) {
            try {
                impl.testConnection();
                result.put("reachable", true);
                result.put("lastError", null);
            } catch (Exception e) {
                result.put("reachable", false);
                result.put("lastError", e.getMessage());
            }
        } else {
            result.put("reachable", false);
            result.put("lastError", "JavaMailSenderImpl is not configured");
        }
        return result;
    }

    private void ensureTemplateFileExists() {
        synchronized (templateLock) {
            Path path = resolveTemplatePath();
            if (Files.isRegularFile(path)) {
                return;
            }
            try {
                if (path.getParent() != null) {
                    Files.createDirectories(path.getParent());
                }
                Files.writeString(path, DEFAULT_TEMPLATE, StandardCharsets.UTF_8);
                logger.info("Created default email template at {}", path.toAbsolutePath());
            } catch (IOException e) {
                logger.warn("Could not create default email template {}: {}", path, e.getMessage());
            }
        }
    }

    private Path resolveTemplatePath() {
        String target = (templateFilePath == null || templateFilePath.isBlank())
                ? "email-template.txt"
                : templateFilePath.trim();
        return Path.of(target);
    }

    private String sanitizeFilename(String attachmentName) {
        if (attachmentName == null || attachmentName.isBlank()) {
            return "Staff_Record.pdf";
        }
        String cleaned = attachmentName.replaceAll("[\\r\\n\\\\/:*?\"<>|]", "_").trim();
        return cleaned.toLowerCase().endsWith(".pdf") ? cleaned : cleaned + ".pdf";
    }
}
