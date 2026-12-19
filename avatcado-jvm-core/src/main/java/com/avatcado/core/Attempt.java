package com.avatcado.core;

import java.time.Duration;

/** One completed attempt. Number starts at one, status is zero for transport failures, code is null on success. */
public record Attempt(Operation operation, int number, int status, String code, String requestId,
                      Duration elapsed, boolean willRetry) {
    @Override public String toString() {
        return "Attempt[operation=" + operation + ", number=" + number + ", status=" + status
            + ", elapsed=" + elapsed + ", willRetry=" + willRetry + "]";
    }
}
