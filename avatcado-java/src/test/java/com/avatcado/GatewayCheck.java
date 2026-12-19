package com.avatcado;

import com.avatcado.core.RateLimit;
import com.avatcado.core.WireJson;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Standalone installed-package consumer. The gateway must attest the revision and approve the full
 * request set before releasing responses. This runner accepts only a local gateway and synthetic key.
 */
public final class GatewayCheck {
    private static final String KEY = "avat_test_sdk_fixture";
    private static final Duration BUDGET = Duration.ofMinutes(5);

    private GatewayCheck() {}

    public static void main(String[] args) {
        try {
            var url = origin(System.getenv("AVATCADO_BASE_URL"));
            var fixture = WireJson.readObject(Files.readAllBytes(Path.of(args.length == 0 ? "contract.json" : args[0])));
            check(url, fixture);
            System.out.println("Java gateway checks passed");
        } catch (Exception | AssertionError failure) {
            System.err.println("Java gateway checks failed");
            System.exit(1);
        }
    }

    static URI origin(String url) {
        if (url == null || !url.matches("http://127[.]0[.]0[.]1:[1-9][0-9]{0,4}") || URI.create(url).getPort() > 65535)
            throw new IllegalArgumentException("Expected an explicit loopback gateway");
        return URI.create(url);
    }

    private static void check(URI url, Map<String, Object> fixture) throws Exception {
        same(1, fixture.get("version"));
        var cases = (List<?>) fixture.get("cases");
        same(53, cases.size());
        var http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).proxy(HttpClient.Builder.NO_PROXY)
            .followRedirects(HttpClient.Redirect.NEVER).build();
        var client = AvatcadoClient.builder().apiKey(KEY).baseUrl(url).maxRetries(0)
            .timeout(BUDGET).totalTimeout(BUDGET).httpClient(http).build();
        var workers = Executors.newFixedThreadPool(cases.size());
        try {
            var jobs = new ArrayList<Future<Void>>();
            for (Object value : cases) {
                jobs.add(workers.submit(() -> {
                    verify(client, object(value));
                    return null;
                }));
            }
            for (var job : jobs) job.get(310, TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
        }

        var request = HttpRequest.newBuilder(url.resolve("/__sdk/callbacks")).timeout(BUDGET)
            .header("authorization", "Bearer " + KEY).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        same(200, response.statusCode());
        var events = WireJson.readObject(("{\"items\":" + response.body() + "}").getBytes(StandardCharsets.UTF_8));
        var expected = new ArrayList<>();
        for (Object value : cases) expected.addAll((List<?>) object(value).getOrDefault("callbacks", List.of()));
        same(expected, events.get("items"));
        same(5, expected.size());
        for (var entry : expected) verifyCallback(object(entry), (String) fixture.get("webhook_secret"));
    }

    private static void verify(AvatcadoClient client, Map<String, Object> sample) throws Exception {
        var request = object(sample.get("request"));
        var expected = object(sample.get("response"));
        var body = object(expected.get("body"));
        var scoped = client.withRequestId(headers(request).get("x-request-id"));
        RateLimit limit;
        try {
            var response = send(scoped, (String) sample.get("operation"), request);
            same(expected.get("status"), response.status());
            compare(body.get("data"), response.data());
            compare(body.get("meta"), response.meta());
            limit = response.rateLimit();
        } catch (AvatcadoException failure) {
            same(expected.get("status"), failure.status());
            same(object(body.get("meta")).get("request_id"), failure.requestId());
            compare(body.get("error"), failure.error());
            limit = failure.rateLimit();
        }
        var expectedRate = RateLimit.parse(headers(expected));
        same(expectedRate, limit);
    }

    private static void verifyCallback(Map<String, Object> event, String secret) throws Exception {
        var headers = headers(event);
        var body = event.get("body").toString().getBytes(StandardCharsets.UTF_8);
        var time = Instant.ofEpochSecond(Long.parseLong(headers.get("x-avatcado-timestamp")));
        var verifier = new WebhookVerifier(secret, Clock.fixed(time, ZoneOffset.UTC), Duration.ofMinutes(5));
        compare(WireJson.readObject(body), verifier.verify(body, headers));
        try {
            new WebhookVerifier(secret, Clock.fixed(time.plusSeconds(301), ZoneOffset.UTC), Duration.ofMinutes(5))
                .verify(body, headers);
            throw new AssertionError("Expired callback accepted");
        } catch (WebhookVerificationException expected) { }
        var tampered = Arrays.copyOf(body, body.length + 1);
        tampered[body.length] = ' ';
        try {
            verifier.verify(tampered, headers);
            throw new AssertionError("Tampered callback accepted");
        } catch (WebhookVerificationException expected) { }
    }

    private static void require(boolean passed) {
        if (!passed) throw new AssertionError("Unexpected gateway response");
    }

    private static void same(Object expected, Object actual) { require(Objects.equals(expected, actual)); }

    @SuppressWarnings("unchecked")
    static Response<?, ?> send(AvatcadoClient api, String operation, Map<String, Object> request) {
        URI uri = URI.create((String) request.get("path"));
        String[] parts = uri.getPath().split("/");
        var args = new HashMap<>(object(request.getOrDefault("body", Map.of())));
        if (uri.getQuery() != null) {
            for (String item : uri.getQuery().split("&")) {
                var pair = item.split("=");
                Object value = switch (pair[0]) {
                    case "fallback", "cache" -> Boolean.valueOf(pair[1]);
                    case "limit" -> Integer.valueOf(pair[1]);
                    default -> pair[1];
                };
                args.put(pair[0], value);
            }
        }
        var flags = VatOptions.builder();
        if (args.containsKey("requester_vat_number")) flags.requesterVatNumber((String) args.get("requester_vat_number"));
        if (args.containsKey("cache")) flags.cache((boolean) args.get("cache"));
        if (args.containsKey("fallback")) flags.fallback((boolean) args.get("fallback"));
        String number = (String) args.get("vat_number");
        var numbers = (List<String>) args.get("vat_numbers");
        return switch (operation) {
            case "validateVatNumber" -> api.vat().validate(number, flags.build());
            case "batchValidateVatNumbers" -> api.vat().validateBatch(numbers, flags.build());
            case "asyncValidateVatNumber" -> api.vat().submit(number, flags.build());
            case "asyncBatchValidateVatNumbers" -> api.vat().submitBatch(numbers, flags.build());
            case "validateEoriNumber" -> api.eori().validate((String) args.get("eori_number"),
                new EoriOptions((Boolean) args.get("cache")));
            case "listVatRates" -> api.rates().list();
            case "getVatRateByCountry" -> api.rates().get(parts[3]);
            case "getWebhookConfig" -> api.webhooks().getConfig();
            case "putWebhookConfig" -> args.containsKey("enabled")
                ? api.webhooks().setConfig(URI.create((String) args.get("url")), (boolean) args.get("enabled"))
                : api.webhooks().setConfig(URI.create((String) args.get("url")));
            case "deleteWebhookConfig" -> api.webhooks().deleteConfig();
            case "testWebhook" -> api.webhooks().test();
            case "listWebhookDeliveries" -> api.webhooks().listDeliveries(new DeliveryQuery((Integer) args.get("limit"),
                args.containsKey("cursor") ? UUID.fromString((String) args.get("cursor")) : null,
                DeliveryQuery.Status.valueOf(args.get("status").toString().toUpperCase(Locale.ROOT))));
            case "getWebhookDelivery" -> api.webhooks().getDelivery(UUID.fromString(parts[4]));
            case "replayWebhookDelivery" -> api.webhooks().replayDelivery(UUID.fromString(parts[4]));
            default -> throw new AssertionError("Unexpected operation");
        };
    }

    // Every wire field must have a typed accessor. Additional fields intentionally fail this check.
    static void compare(Object expected, Object actual) throws Exception {
        if (expected instanceof Map<?, ?> fields) {
            for (var entry : fields.entrySet()) {
                String key = (String) entry.getKey();
                Object value;
                if (actual instanceof Map<?, ?> map) {
                    require(map.containsKey(key));
                    value = map.get(key);
                } else {
                    String name = java.util.regex.Pattern.compile("_([a-z])").matcher(key)
                        .replaceAll(m -> m.group(1).toUpperCase(Locale.ROOT));
                    value = actual.getClass().getMethod(name).invoke(actual);
                }
                compare(entry.getValue(), value);
            }
        } else if (expected instanceof List<?> list) {
            var values = (List<?>) actual;
            same(list.size(), values.size());
            for (int i = 0; i < list.size(); i++) compare(list.get(i), values.get(i));
        } else if (actual instanceof BigDecimal decimal) {
            same(0, decimal.compareTo(new BigDecimal(expected.toString())));
        } else if (actual instanceof Instant) same(Instant.parse((String) expected), actual);
        else if (actual instanceof UUID || actual instanceof URI) same(expected, actual.toString());
        else if (actual instanceof Enum<?> entry) same(expected, entry.name().toLowerCase(Locale.ROOT));
        else same(expected, actual);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> object(Object value) { return (Map<String, Object>) value; }

    @SuppressWarnings("unchecked")
    static Map<String, String> headers(Map<String, Object> record) {
        return (Map<String, String>) record.get("headers");
    }
}
