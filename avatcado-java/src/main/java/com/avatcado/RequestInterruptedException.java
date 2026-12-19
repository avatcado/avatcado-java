package com.avatcado;

/** Blocking call interrupted. The interrupt flag has been restored. */
public final class RequestInterruptedException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    RequestInterruptedException() { super("interrupted"); }
}
