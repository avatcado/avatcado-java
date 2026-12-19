package com.avatcado;

import com.avatcado.core.CoreException;
import com.avatcado.core.RateLimit;
import java.util.*;

/** Base failure type with safe default formatting. Access structured problem data only in trusted code. */
public class AvatcadoException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final int status;
    private final transient ApiProblem problem;
    private final transient String requestId, validationId;
    private final transient RateLimit rateLimit;
    private final boolean retryable;

    AvatcadoException(CoreException source) {
        this(source.status(), Decoder.problem(source.code(), source.error()),
            text(source.meta().get("request_id")), text(source.meta().get("validation_id")),
            source.rateLimit(), source.retryable());
    }

    AvatcadoException(String code) {
        this(0, Decoder.problem(code, Map.of()), null, null, RateLimit.parse(Map.of()), false);
    }

    AvatcadoException(int status, ApiProblem problem, String requestId, String validationId,
                      RateLimit rateLimit, boolean retryable) {
        super(status == 0 ? "Avatcado client failure" : "Avatcado request failed (HTTP " + status + ")");
        this.status = status;
        this.problem = problem;
        this.requestId = requestId;
        this.validationId = validationId;
        this.rateLimit = rateLimit;
        this.retryable = retryable;
    }

    /** HTTP status or zero if there was no HTTP response. */
    public int status() { return status; }
    /** API or local failure code. */
    public String code() { return problem.code(); }
    /** Structured problem details. May contain untrusted customer data. */
    public ApiProblem error() { return problem; }
    /** HTTP request ID, when available. */
    public String requestId() { return requestId; }
    /** Associated validation ID, when available. */
    public String validationId() { return validationId; }
    /** Rate limits and server-provided retry delay. */
    public RateLimit rateLimit() { return rateLimit; }
    /** Whether the operation is safe to repeat and its failure may be transient. */
    public boolean retryable() { return retryable; }

    private static String text(Object value) { return value instanceof String s ? s : null; }

    static AvatcadoException from(CoreException source) {
        if (source.code().equals("invalid_response")) return new InvalidResponseException(source);
        return switch (source.status()) {
            case 0 -> new ConnectionException(source);
            case 400, 422 -> new InvalidRequestException(source);
            case 401 -> new AuthenticationException(source);
            case 403 -> new PermissionException(source);
            case 404 -> new NotFoundException(source);
            case 429 -> new RateLimitException(source);
            case 502, 503, 504 -> new UnavailableException(source);
            default -> new AvatcadoException(source);
        };
    }
}
