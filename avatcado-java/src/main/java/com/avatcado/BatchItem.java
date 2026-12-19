package com.avatcado;

/** One completed check or one failed check. A completed check can report valid false. */
public sealed interface BatchItem {
    /** Normalized number associated with this outcome. */
    String vatNumber();

    /** Registry answer and per-item metadata. */
    record Checked(VatResult data, ItemMeta meta) implements BatchItem {
        @Override public String vatNumber() { return data.vatNumber(); }
        @Override public String toString() { return "BatchItem.Checked[redacted]"; }
    }

    /** Failed item. The error carries the normalized VAT number even with older metadata. */
    record Failed(ValidationError error, FailureMeta meta) implements BatchItem {
        @Override public String vatNumber() { return error.vatNumber(); }
        @Override public String toString() { return "BatchItem.Failed[redacted]"; }
    }

    /** Older API responses include a VAT number only in this object. */
    record FailureMeta(String vatNumber) {
        @Override public String toString() { return "FailureMeta[redacted]"; }
    }
}
