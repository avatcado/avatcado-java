package com.avatcado;

import java.util.*;

/** Delivery history filters. Null fields use the server defaults. The page size is between 1 and 50. */
public record DeliveryQuery(Integer limit, UUID cursor, Status status) {
    /** Filter receiver outcomes. */
    public enum Status {
        /** Receiver acknowledged the delivery. */
        SUCCESS,
        /** Receiver was unreachable or rejected the delivery. */
        FAILED
    }

    /** First page with no filters. */
    public static DeliveryQuery defaults() { return new DeliveryQuery(null, null, null); }

    Map<String, Object> arguments() {
        var result = new LinkedHashMap<String, Object>();
        if (limit != null) result.put("limit", limit);
        if (cursor != null) result.put("cursor", cursor.toString());
        if (status != null) result.put("status", status.name().toLowerCase(Locale.ROOT));
        return result;
    }

    @Override public String toString() { return "DeliveryQuery[redacted]"; }
}
