package com.avatcado;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A page of delivery attempts. Continue with the last delivery ID when hasMore is true. */
public record DeliveryPage(List<Delivery> deliveries, boolean hasMore) {
    /** Makes a defensive copy of the supplied collections. */
    public DeliveryPage {
        deliveries = List.copyOf(deliveries);
    }

    /** Returns the next cursor when more deliveries are available. */
    public Optional<UUID> nextCursor() {
        return hasMore && !deliveries.isEmpty() ? Optional.of(deliveries.get(deliveries.size() - 1).id()) : Optional.empty();
    }
    @Override public String toString() { return "DeliveryPage[redacted]"; }
}
