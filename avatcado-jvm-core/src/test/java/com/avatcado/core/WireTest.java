package com.avatcado.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WireTest {
    @Test void preservesNullsRejectsAmbiguousEncodingsAndFreezesCollections() {
        var input = "{\"b\":[null,{\"x\":false}],\"name\":\"München\"}".getBytes(StandardCharsets.UTF_8);
        var obj = WireJson.readObject(input);
        assertArrayEquals(input, WireJson.write(obj));
        assertThrows(UnsupportedOperationException.class, obj::clear);
        assertThrows(UnsupportedOperationException.class, ((List<?>) obj.get("b"))::clear);
        for (String invalid : List.of("[]", "{}{}", "{\"a\":2,\"a\":3}", "{")) {
            assertThrows(CoreException.class, () -> WireJson.readObject(invalid.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Test void hidesIdentifiersAndDefendsArrays() {
        var body = "private".getBytes(StandardCharsets.UTF_8);
        var reply = new WireReply(200, Map.of("X-Request-ID", "private"), body);
        body[0] = 0;
        reply.body()[0] = 1;
        assertEquals('p', reply.body()[0]);
        assertFalse(reply.toString().contains("private"));
        assertThrows(UnsupportedOperationException.class, reply.headers()::clear);
        assertEquals(Duration.ofSeconds(30), RateLimit.parse(Map.of("Retry-After", "30")).retryAfter());
    }

    @Test void preservesRateHeadersAndDropsInvalidValues() {
        var headers = RateLimit.parse(Map.of("x-ratelimit-limit", "500", "X-RateLimit-Remaining", "499",
            "x-ratelimit-reset", "2026-02-01T00:00:00Z", "x-burst-limit", "30",
            "x-burst-remaining", "29", "Retry-After", "Fri, 02 Jan 1970 00:00:00 GMT"));
        assertEquals(500, headers.limit());
        assertEquals(499, headers.remaining());
        assertEquals(30, headers.burstLimit());
        assertEquals(29, headers.burstRemaining());
        assertEquals(Duration.ZERO, headers.retryAfter());
        assertEquals(java.time.Instant.parse("2026-02-01T00:00:00Z"), headers.reset());
        assertEquals(RateLimit.EMPTY, RateLimit.parse(Map.of("x-burst-limit", "NaN", "x-ratelimit-limit", "-1",
            "x-ratelimit-reset", "unparseable", "Retry-After", "never")));
    }
}
