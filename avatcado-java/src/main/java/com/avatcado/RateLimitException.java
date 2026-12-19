package com.avatcado;

import com.avatcado.core.CoreException;

/** Burst or monthly limit exceeded. Inspect the error code and retry delay. */
public final class RateLimitException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    RateLimitException(CoreException source) { super(source); }
}
