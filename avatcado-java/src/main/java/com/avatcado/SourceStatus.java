package com.avatcado;

/** Describes the answer's provenance independently from the validity flag. */
public enum SourceStatus {
    /** Fresh registry answer. */
    LIVE,
    /** Reused answer from the cache. */
    CACHED,
    /** Registry unavailable, previous answer used. */
    UNAVAILABLE,
    /** A suspected registry problem caused a prior row to be served. */
    DEGRADED,
    /** A national register confirmed the number. */
    FALLBACK,
    /** New source status from a future API version. */
    UNKNOWN
}
