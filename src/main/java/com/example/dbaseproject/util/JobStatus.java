package com.example.dbaseproject.util;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public class JobStatus {

    private final int total;
    private final AtomicInteger sent = new AtomicInteger(0);
    private final AtomicInteger failed = new AtomicInteger(0);
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final List<String> failedEmails = new CopyOnWriteArrayList<>();
    private final Map<String, String> failureDetails = new ConcurrentHashMap<>();
    private volatile boolean done = false;

    public JobStatus(int total) {
        this.total = total;
    }

    public int getTotal() {
        return total;
    }

    public int getSent() {
        return sent.get();
    }

    public int getFailed() {
        return failed.get();
    }

    public boolean isDone() {
        return done;
    }

    public List<String> getFailures() {
        return List.copyOf(failures);
    }

    public List<String> getFailedEmails() {
        return List.copyOf(failedEmails);
    }

    public Map<String, String> getFailureDetails() {
        return Map.copyOf(failureDetails);
    }

    public void incrementSent() {
        sent.incrementAndGet();
    }

    public void incrementFailed(String reason) {
        incrementFailed(reason, null);
    }

    public void incrementFailed(String reason, String email) {
        failed.incrementAndGet();
        if (reason != null && !reason.isBlank()) {
            failures.add(reason);
        }
        if (email != null && !email.isBlank()) {
            String trimmed = email.trim();
            failedEmails.add(trimmed);
            failureDetails.put(trimmed.toLowerCase(Locale.ROOT), reason != null ? reason : "Failed to send");
        }
    }

    public void markDone() {
        this.done = true;
    }
}
