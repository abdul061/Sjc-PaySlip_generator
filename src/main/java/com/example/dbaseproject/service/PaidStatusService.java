package com.example.dbaseproject.service;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PaidStatusService {

    private static final Logger logger = LoggerFactory.getLogger(PaidStatusService.class);
    private static final DateTimeFormatter KEY_FMT = DateTimeFormatter.ofPattern("yyyy-MM", Locale.ENGLISH);
    private static final List<DateTimeFormatter> PERIOD_PARSERS = List.of(
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("yyyy-MM", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("MM/yyyy", Locale.ENGLISH)
    );

    private final ObjectMapper objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final Object fileLock = new Object();

    @Value("${payslip.paid.status.file:paid-status.json}")
    private String paidStatusFilePath;

    public Map<String, DeptPaidStatus> getPaidStatusForMonth(String monthYear) {
        String monthKey = toMonthKey(monthYear);
        synchronized (fileLock) {
            Map<String, Map<String, DeptPaidStatus>> all = readAllLocked();
            Map<String, DeptPaidStatus> forMonth = all.get(monthKey);
            return forMonth != null ? new LinkedHashMap<>(forMonth) : Map.of();
        }
    }

    public Map<String, DeptPaidStatus> markPaid(String monthYear,
                                                List<String> departments,
                                                boolean paid,
                                                String jobId) {
        String monthKey = toMonthKey(monthYear);
        synchronized (fileLock) {
            Map<String, Map<String, DeptPaidStatus>> all = readAllLocked();
            Map<String, DeptPaidStatus> monthMap = all.computeIfAbsent(monthKey, k -> new LinkedHashMap<>());

            String ts = paid ? Instant.now().toString() : null;
            String effectiveJobId = paid ? jobId : null;

            if (departments != null) {
                for (String rawDept : departments) {
                    if (rawDept == null || rawDept.isBlank()) {
                        continue;
                    }
                    String trimmed = rawDept.trim();
                    String existingKey = findCaseInsensitiveKey(monthMap, trimmed);
                    String targetKey = existingKey != null ? existingKey : trimmed;
                    monthMap.put(targetKey, new DeptPaidStatus(paid, effectiveJobId, ts));
                }
            }

            writeAllLocked(all);
            return new LinkedHashMap<>(monthMap);
        }
    }

    public String toMonthKey(String monthYear) {
        if (monthYear != null && !monthYear.isBlank()) {
            String trimmed = monthYear.trim();
            for (DateTimeFormatter fmt : PERIOD_PARSERS) {
                try {
                    return YearMonth.parse(trimmed, fmt).format(KEY_FMT);
                } catch (DateTimeParseException ignored) {
                }
            }
        }
        return YearMonth.now().format(KEY_FMT);
    }

    private String findCaseInsensitiveKey(Map<String, DeptPaidStatus> map, String dept) {
        for (String key : map.keySet()) {
            if (key.equalsIgnoreCase(dept)) {
                return key;
            }
        }
        return null;
    }

    private Map<String, Map<String, DeptPaidStatus>> readAllLocked() {
        Path path = resolvePath();
        if (!Files.isRegularFile(path)) {
            return new LinkedHashMap<>();
        }
        try {
            if (Files.size(path) == 0) {
                return new LinkedHashMap<>();
            }
            Map<String, Map<String, DeptPaidStatus>> parsed =
                    objectMapper.readValue(path.toFile(), new TypeReference<>() {
                    });
            return parsed != null ? new LinkedHashMap<>(parsed) : new LinkedHashMap<>();
        } catch (IOException e) {
            logger.warn("Could not read {}: {}", path, e.getMessage());
            return new LinkedHashMap<>();
        }
    }

    private void writeAllLocked(Map<String, Map<String, DeptPaidStatus>> data) {
        Path path = resolvePath();
        try {
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            objectMapper.writeValue(path.toFile(), data);
        } catch (IOException e) {
            logger.error("Could not write {}: {}", path, e.getMessage());
        }
    }

    private Path resolvePath() {
        String configured = (paidStatusFilePath == null || paidStatusFilePath.isBlank())
                ? "paid-status.json"
                : paidStatusFilePath.trim();
        return Path.of(configured);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DeptPaidStatus(boolean paid, String jobId, String ts) {
    }
}
