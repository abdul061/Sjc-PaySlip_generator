package com.example.dbaseproject.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;

public final class CurrencyUtil {

    private static final String MISSING = "\u2014";
    private static final String RUPEE = "\u20B9";
    private static final List<String> CURRENCY_TOKENS = List.of(
            "BASIC", "HRA", "ALLOW", "PF", "TAX", "DEDUCT", "SALARY", "NET", "GROSS"
    );

    private CurrencyUtil() {
    }

    public static String format(Object value) {
        BigDecimal amount = parseAmount(value);
        if (amount == null) {
            return MISSING;
        }
        return formatBigDecimal(amount);
    }

    public static String formatBigDecimal(BigDecimal amount) {
        if (amount == null) {
            return MISSING;
        }
        BigDecimal scaled = amount.setScale(2, RoundingMode.HALF_UP);
        boolean negative = scaled.signum() < 0;
        BigDecimal abs = scaled.abs();

        String plain = abs.toPlainString();
        int dotIdx = plain.indexOf('.');
        String intPart = dotIdx >= 0 ? plain.substring(0, dotIdx) : plain;
        String decPart = dotIdx >= 0 ? plain.substring(dotIdx) : ".00";

        String groupedInt = groupIndian(intPart);
        return (negative ? "-" : "") + RUPEE + groupedInt + decPart;
    }

    public static BigDecimal parseAmount(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number num) {
            return new BigDecimal(num.toString());
        }
        String raw = value.toString().replace(",", "").replace(RUPEE, "").trim();
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static boolean isCurrencyColumn(String columnName) {
        if (columnName == null || columnName.isBlank()) {
            return false;
        }
        String upper = columnName.trim().toUpperCase(Locale.ROOT);
        if ("WORKING_DA".equals(upper)) {
            return false;
        }
        for (String token : CURRENCY_TOKENS) {
            if (upper.contains(token)) {
                return true;
            }
        }
        // Match DA as a standalone/delimited token so DATE/UPDATED columns are not formatted as currency
        return upper.matches("(^|.*[^A-Z0-9])DA([^A-Z0-9].*|$)");
    }

    private static String groupIndian(String digits) {
        int len = digits.length();
        if (len <= 3) {
            return digits;
        }
        String lastThree = digits.substring(len - 3);
        String prefix = digits.substring(0, len - 3);
        StringBuilder sb = new StringBuilder();
        int prefixLen = prefix.length();
        for (int i = 0; i < prefixLen; i++) {
            sb.append(prefix.charAt(i));
            int remaining = prefixLen - 1 - i;
            if (remaining > 0 && remaining % 2 == 0) {
                sb.append(',');
            }
        }
        sb.append(',').append(lastThree);
        return sb.toString();
    }
}
