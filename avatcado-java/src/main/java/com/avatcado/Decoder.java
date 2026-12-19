package com.avatcado;

import com.avatcado.core.WireResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;

/** One boundary for all untrusted JSON. Never coerce an absent or malformed valid flag to false. */
final class Decoder {
    private Decoder() {}

    private record Fields(Map<String, Object> values) {
        @Override public String toString() { return "Fields[redacted]"; }

        @SuppressWarnings("unchecked")
        static Fields of(Object value) {
            if (!(value instanceof Map<?, ?>)) throw malformed();
            return new Fields((Map<String, Object>) value);
        }

        boolean has(String name) { return values.containsKey(name); }
        Fields child(String name) { return of(values.get(name)); }
        <T> List<T> list(String name, Function<Fields, T> decode) {
            if (!(values.get(name) instanceof List<?> items)) throw malformed();
            return items.stream().map(Fields::of).map(decode).toList();
        }
        String text(String name) {
            if (!(values.get(name) instanceof String value)) throw malformed();
            return value;
        }
        String optional(String name) { return values.get(name) == null ? null : text(name); }
        boolean flag(String name) {
            if (!(values.get(name) instanceof Boolean value)) throw malformed();
            return value;
        }
        Boolean optionalFlag(String name) { return values.get(name) == null ? null : flag(name); }
        int count(String name) {
            if (!(values.get(name) instanceof Integer value) || value < 0) throw malformed();
            return value;
        }
        Integer optionalCount(String name) { return values.get(name) == null ? null : count(name); }
        BigDecimal decimal(String name) {
            if (!(values.get(name) instanceof Number number)) throw malformed();
            return new BigDecimal(number.toString());
        }
        Instant time(String name) { return Instant.parse(text(name)); }
        Instant optionalTime(String name) { return values.get(name) == null ? null : time(name); }
        UUID id(String name) {
            String text = text(name);
            var id = UUID.fromString(text);
            if (!id.toString().equalsIgnoreCase(text)) throw malformed();
            return id;
        }
        URI url() {
            var url = URI.create(text("url"));
            if (!"https".equals(url.getScheme()) || url.getHost() == null) throw malformed();
            return url;
        }
        String requestId() { return text("request_id"); }
        SourceStatus status() {
            String status = text("source_status");
            try { return SourceStatus.valueOf(status.toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException unknown) { return SourceStatus.UNKNOWN; }
        }
        Company company() {
            if (!has("company")) throw malformed();
            if (values.get("company") == null) return null;
            var company = child("company");
            return new Company(company.text("name"), company.optional("address"));
        }
    }

    private static IllegalArgumentException malformed() { return new IllegalArgumentException("Invalid API response"); }

    private static <D, M extends RequestMeta> Response<D, M> response(WireResponse reply, D data, M meta) {
        return new Response<>(data, meta, reply.rateLimit(), reply.status());
    }

    private static <D> Response<D, RequestInfo> simple(WireResponse reply, D data) {
        return response(reply, data, new RequestInfo(new Fields(reply.meta()).requestId()));
    }

    private static VatResult vatResult(Fields data) {
        return new VatResult(data.flag("valid"), data.text("vat_number"), data.text("country_code"), data.company(),
            data.time("requested_at"), data.optional("consultation_number"));
    }

    static Response<VatResult, VatMeta> vat(WireResponse reply) {
        var meta = new Fields(reply.meta());
        return response(reply, vatResult(new Fields(reply.objectData())),
            new VatMeta(meta.requestId(), meta.optionalCount("request_duration_ms"), meta.optional("mode"),
                meta.text("source"), meta.status(), meta.flag("cached"), meta.flag("stale"), meta.optionalTime("cached_at")));
    }

    static Response<EoriResult, EoriMeta> eori(WireResponse reply) {
        var data = new Fields(reply.objectData());
        var meta = new Fields(reply.meta());
        var result = new EoriResult(data.flag("valid"), data.text("eori_number"), data.text("country_code"),
            data.company(), data.time("requested_at"));
        return response(reply, result,
            new EoriMeta(meta.requestId(), meta.optionalCount("request_duration_ms"), meta.optional("mode"),
                meta.text("source"), meta.status(), meta.flag("cached"), meta.flag("stale"), meta.optionalTime("cached_at")));
    }

    private static ValidationError validationError(Fields error, String fallbackNumber) {
        String number = error.optional("vat_number");
        return new ValidationError(error.text("code"), error.text("message"), number != null ? number : fallbackNumber);
    }

    private static BatchItem item(Fields row, boolean historical) {
        if (row.has("data") == row.has("error")) throw malformed();
        var meta = row.child("meta");
        if (row.has("error")) {
            String oldNumber = meta.optional("vat_number");
            var error = validationError(row.child("error"), oldNumber);
            if (error.vatNumber() == null) throw malformed();
            return new BatchItem.Failed(error, new BatchItem.FailureMeta(oldNumber));
        }
        var provenance = new ItemMeta(meta.optional("source"), meta.has("source_status") ? meta.status() : null,
            meta.optionalFlag("cached"), meta.optionalFlag("stale"), meta.optionalTime("cached_at"));
        if (!historical && (provenance.cached() == null || provenance.stale() == null)) throw malformed();
        return new BatchItem.Checked(vatResult(row.child("data")), provenance);
    }

    private static BatchResult batchResult(Fields data, boolean historical) {
        var results = data.list("results", row -> item(row, historical));
        var s = data.child("summary");
        var summary = new BatchSummary(s.count("total"), s.count("succeeded"), s.count("failed"));
        long failed = results.stream().filter(BatchItem.Failed.class::isInstance).count();
        if (summary.total() != results.size() || summary.failed() != failed
                || summary.succeeded() != results.size() - failed) throw malformed();
        return new BatchResult(results, summary);
    }

    static Response<BatchResult, BatchMeta> batch(WireResponse reply) {
        var meta = new Fields(reply.meta());
        return response(reply, batchResult(new Fields(reply.objectData()), false), new BatchMeta(meta.requestId(),
            meta.optionalCount("request_duration_ms"), meta.optional("mode")));
    }

    static Response<Submission, RequestInfo> submission(WireResponse reply) {
        var data = new Fields(reply.objectData());
        if (!data.text("status").equals("pending")) throw malformed();
        return simple(reply, new Submission(data.id("request_id"), SubmissionStatus.PENDING, data.text("vat_number")));
    }

    static Response<BatchSubmission, RequestInfo> batchSubmission(WireResponse reply) {
        var data = new Fields(reply.objectData());
        int accepted = data.count("accepted"), total = data.count("total");
        var rejected = data.list("rejected", row -> new Rejection(row.text("vat_number"),
            validationError(row.child("error"), null)));
        var status = accepted == 0 ? SubmissionStatus.COMPLETED : SubmissionStatus.PENDING;
        UUID batchId = data.optional("batch_id") == null ? null : data.id("batch_id");
        if (!data.has("batch_id") || (accepted == 0) != (batchId == null) || total - accepted != rejected.size()
                || !status.name().toLowerCase(Locale.ROOT).equals(data.text("status"))) throw malformed();
        return simple(reply, new BatchSubmission(batchId, status, total, accepted, rejected));
    }

    private static VatRate rateData(Fields data) {
        var others = data.list("other_rates", row -> new OtherRate(row.decimal("rate"), row.text("type")));
        return new VatRate(data.text("country_code"), data.text("country_name"), data.text("currency"),
            data.decimal("standard_rate"), others, data.time("updated_at"));
    }

    static Response<VatRate, RatesMeta> rate(WireResponse reply) {
        return response(reply, rateData(new Fields(reply.objectData())), new RatesMeta(new Fields(reply.meta()).requestId(), null));
    }

    static Response<List<VatRate>, RatesMeta> rates(WireResponse reply) {
        var rates = reply.listData().stream().map(Fields::new).map(Decoder::rateData).toList();
        var meta = new Fields(reply.meta());
        if (meta.count("count") != rates.size()) throw malformed();
        return response(reply, rates, new RatesMeta(meta.requestId(), rates.size()));
    }

    static Response<WebhookConfig, RequestInfo> config(WireResponse reply) {
        var data = new Fields(reply.objectData());
        return simple(reply, new WebhookConfig(data.url(), data.text("signing_secret"), data.flag("enabled"),
            data.time("created_at")));
    }

    static Response<Deletion, RequestInfo> deletion(WireResponse reply) {
        return simple(reply, new Deletion(new Fields(reply.objectData()).flag("deleted")));
    }

    static Response<DeliveryOutcome, RequestInfo> outcome(WireResponse reply) {
        var data = new Fields(reply.objectData());
        return simple(reply, new DeliveryOutcome(data.flag("success"), data.optionalCount("status_code"),
            data.optionalCount("duration_ms")));
    }

    private static Delivery delivery(Fields data) {
        return new Delivery(data.id("id"), data.text("event_type"), data.url(), data.flag("success"),
            data.optionalCount("response_status"), data.optionalCount("duration_ms"), data.count("attempt_number"),
            data.time("created_at"));
    }

    static Response<DeliveryPage, RequestInfo> deliveries(WireResponse reply) {
        var data = new Fields(reply.objectData());
        var page = new DeliveryPage(data.list("deliveries", Decoder::delivery), data.flag("has_more"));
        if (page.hasMore() && page.deliveries().isEmpty()) throw malformed();
        return simple(reply, page);
    }

    static Response<DeliveryDetail, RequestInfo> detail(WireResponse reply) {
        var data = new Fields(reply.objectData());
        var d = delivery(data);
        var headers = new LinkedHashMap<String, String>();
        var row = data.child("request_headers");
        row.values.keySet().forEach(key -> headers.put(key, row.text(key)));
        return simple(reply, new DeliveryDetail(d.id(), d.eventType(), d.url(), d.success(), d.responseStatus(),
            d.durationMs(), d.attemptNumber(), d.createdAt(), data.child("request_payload").values, headers,
            data.optional("response_body")));
    }

    private static WebhookMeta webhookMeta(Fields meta) {
        String id = meta.requestId();
        if (id.isBlank()) throw malformed();
        return new WebhookMeta(id, meta.optional("source"), meta.has("source_status") ? meta.status() : null,
            meta.optionalFlag("cached"), meta.optionalFlag("stale"), meta.optionalTime("cached_at"));
    }

    static WebhookEvent event(Map<String, Object> fields) {
        var payload = new Fields(fields);
        var data = payload.child("data");
        var created = payload.time("created_at");
        return switch (payload.text("event")) {
            case "test" -> new WebhookEvent.Test(new WebhookEvent.TestMessage(data.text("message")), created);
            case "validation.completed" -> new WebhookEvent.Completed(vatResult(data),
                webhookMeta(payload.child("meta")), created);
            case "validation.failed" -> new WebhookEvent.Failed(
                new WebhookEvent.FailedValidation(data.text("vat_number"), data.optional("requester_vat_number")),
                webhookMeta(payload.child("meta")), validationError(payload.child("error"), data.text("vat_number")), created);
            case "batch.completed" -> {
                var result = batchResult(data, true);
                yield new WebhookEvent.BatchCompleted(new WebhookEvent.BatchCompletion(data.id("batch_id"),
                    result.results(), result.summary()), created);
            }
            default -> throw malformed();
        };
    }

    static ApiProblem problem(String code, Map<String, Object> error) {
        var f = new Fields(error);
        try {
            var details = f.has("details")
                ? f.list("details", d -> new FieldError(d.text("field"), d.text("message"))) : List.<FieldError>of();
            String docs = f.optional("docs_url");
            String upgrade = f.optional("upgrade_url");
            URI docsUrl = docs != null && docs.matches("https://docs[.]avatcado[.]com/errors/[a-z0-9_]+") ? URI.create(docs) : null;
            URI upgradeUrl = upgrade != null && upgrade.matches("https://(www[.])?avatcado[.]com/dashboard/billing")
                ? URI.create(upgrade) : null;
            return new ApiProblem(code, f.optional("message"), docsUrl, f.optional("vat_number"),
                f.optional("requester_vat_number"), f.optional("eori_number"), f.optional("plan"),
                f.optionalCount("limit"), f.optionalTime("resets_at"), upgradeUrl, details);
        } catch (RuntimeException malformed) {
            return new ApiProblem(code, null, null, null, null, null, null, null, null, null, List.of());
        }
    }
}
