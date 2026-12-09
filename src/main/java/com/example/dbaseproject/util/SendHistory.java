package com.example.dbaseproject.util;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class SendHistory {

    private static final int MAX_ENTRIES = 50;
    private final List<Entry> entries = new ArrayList<>();

    public synchronized void add(Entry entry) {
        if (entry == null) {
            return;
        }
        entries.add(0, entry);
        while (entries.size() > MAX_ENTRIES) {
            entries.remove(entries.size() - 1);
        }
    }

    public synchronized List<Entry> list() {
        return List.copyOf(entries);
    }

    public record Entry(
            String jobId,
            String timestamp,
            String monthYear,
            List<String> departments,
            int total,
            int sent,
            int failed,
            List<String> failedEmails,
            String sentBy,
            String clientIp
    ) {
    }
}
