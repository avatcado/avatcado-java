package com.avatcado.core;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/** API rate headers. Missing or malformed values are null. */
public record RateLimit(Integer limit, Integer remaining, Instant reset, Integer burstLimit,
                        Integer burstRemaining, Duration retryAfter) {
    static final RateLimit EMPTY = new RateLimit(null, null, null, null, null, null);

    // Missing headers permit local backoff. Never shorten an ambiguous server delay.
    boolean validDelay(Map<String, String> headers) {
        return retryAfter != null || !headers.containsKey("retry-after");
    }

    /** Decodes rate and burst limits plus Retry-After in seconds or HTTP date format. */
    public static RateLimit parse(Map<String, String> headers) {
        var h = WireJson.headers(headers);
        return new RateLimit(number(h.get("x-ratelimit-limit")), number(h.get("x-ratelimit-remaining")),
            instant(h.get("x-ratelimit-reset")), number(h.get("x-burst-limit")),
            number(h.get("x-burst-remaining")), delay(h.get("retry-after")));
    }

    private static Integer number(String text) {
        try {
            return text != null && text.matches("[0-9]+") ? Integer.valueOf(text) : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Instant instant(String text) {
        try {
            return text == null ? null : Instant.parse(text);
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    private static Duration delay(String text) {
        if (text == null) return null;
        if (text.matches("[0-9]+")) {
            try { return Duration.ofSeconds(Long.parseLong(text)); }
            catch (NumberFormatException ignored) { return Duration.ofSeconds(Long.MAX_VALUE); }
        }
        try {
            var date = ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
            var delay = Duration.between(Instant.now(), date);
            return delay.isNegative() ? Duration.ZERO : delay;
        } catch (DateTimeException ignored) {
            return null;
        }
    }
}
