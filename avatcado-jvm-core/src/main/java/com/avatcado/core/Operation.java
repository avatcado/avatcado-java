package com.avatcado.core;

import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Closed set of supported endpoints. Identifiers are passed separately from paths. */
public enum Operation {
    /** Looks up a VAT or GST number. */
    VALIDATE_VAT_NUMBER("GET", "/v1/validate", "vat_number", "requester_vat_number", "cache", "fallback"),
    /** Looks up a customs registration. */
    VALIDATE_EORI_NUMBER("GET", "/v1/eori/validate", "eori_number", "cache"),
    /** Validates up to fifty entries synchronously. */
    BATCH_VALIDATE_VAT_NUMBERS("POST", "/v1/validate/batch", "vat_numbers", "requester_vat_number", "cache", "fallback"),
    /** Submits one validation to the queue. */
    ASYNC_VALIDATE_VAT_NUMBER("POST", "/v1/validate/async", "vat_number", "requester_vat_number", "cache", "fallback"),
    /** Submits a batch to the queue. */
    ASYNC_BATCH_VALIDATE_VAT_NUMBERS("POST", "/v1/validate/async/batch", "vat_numbers", "requester_vat_number", "cache", "fallback"),
    /** Lists all rates. */
    LIST_VAT_RATES("GET", "/v1/rates"),
    /** Reads one country's rates. */
    GET_VAT_RATE_BY_COUNTRY("GET", "/v1/rates/{country_code}", "country_code"),
    /** Retrieves the webhook URL and signing secret. */
    GET_WEBHOOK_CONFIG("GET", "/v1/webhooks/config"),
    /** Creates or updates webhook configuration. */
    PUT_WEBHOOK_CONFIG("PUT", "/v1/webhooks/config", "url", "enabled"),
    /** Deletes webhook configuration. */
    DELETE_WEBHOOK_CONFIG("DELETE", "/v1/webhooks/config"),
    /** Sends a test event. */
    TEST_WEBHOOK("POST", "/v1/webhooks/test"),
    /** Reads a page of recorded deliveries. */
    LIST_WEBHOOK_DELIVERIES("GET", "/v1/webhooks/deliveries", "limit", "cursor", "status"),
    /** Reads one recorded delivery. */
    GET_WEBHOOK_DELIVERY("GET", "/v1/webhooks/deliveries/{id}", "id"),
    /** Replays one recorded delivery to the current endpoint. */
    REPLAY_WEBHOOK_DELIVERY("POST", "/v1/webhooks/deliveries/{id}/replay", "id");

    private final String method;
    private final String path;
    private final List<String> fields;

    Operation(String method, String path, String... fields) {
        this.method = method;
        this.path = path;
        this.fields = List.of(fields);
    }

    /** HTTP method used by this operation. */
    public String method() { return method; }
    /** Path template suitable for tracing without customer data. */
    public String path() { return path; }

    record Target(URI uri, byte[] body) {
        @Override public String toString() { return "Target[redacted]"; }
    }

    Target target(URI baseUrl, Map<String, ?> arguments) {
        if (!fields.containsAll(arguments.keySet())) throw invalid();
        var values = new LinkedHashMap<String, Object>();
        String resolved = path;
        for (String field : fields) {
            Object value = arguments.get(field);
            if (value == null) {
                if (field.equals(fields.get(0)) && this != LIST_WEBHOOK_DELIVERIES) throw invalid();
                continue;
            }
            if (!valid(field, value)) throw invalid();
            String marker = "{" + field + "}";
            if (resolved.contains(marker)) {
                String segment = value.toString();
                if (field.equals("country_code")) segment = segment.toUpperCase(Locale.ROOT);
                resolved = resolved.replace(marker, segment);
            } else values.put(field, value);
        }
        byte[] body = new byte[0];
        if (!values.isEmpty()) {
            if (method.equals("GET")) {
                var query = new StringJoiner("&", "?", "");
                values.forEach((key, value) -> query.add(key + "=" +
                    URLEncoder.encode(value.toString(), StandardCharsets.UTF_8).replace("+", "%20")));
                resolved += query;
            } else body = WireJson.write(values);
        }
        return new Target(baseUrl.resolve(resolved), body);
    }

    private boolean valid(String name, Object value) {
        return switch (name) {
            case "fallback", "enabled", "cache" -> value instanceof Boolean;
            case "country_code" -> value instanceof String country && country.matches("[a-zA-Z]{2}");
            case "id", "cursor" -> value instanceof String uuid &&
                uuid.matches("(?i)[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}");
            case "limit" -> value instanceof Integer n && n >= 1 && n <= 50;
            case "status" -> "success".equals(value) || "failed".equals(value);
            case "url" -> value instanceof String url && validWebhookUrl(url);
            case "vat_numbers" -> value instanceof List<?> numbers && !numbers.isEmpty()
                && numbers.size() <= (this == BATCH_VALIDATE_VAT_NUMBERS ? 50 : 1000)
                && numbers.stream().allMatch(item -> item instanceof String text && !text.isBlank());
            default -> value instanceof String text && !text.isBlank();
        };
    }

    private static boolean validWebhookUrl(String text) {
        try {
            var uri = new URI(text);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                && uri.getRawUserInfo() == null && uri.getRawFragment() == null;
        } catch (URISyntaxException ignored) {
            return false;
        }
    }

    private IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid arguments for " + name());
    }
}
