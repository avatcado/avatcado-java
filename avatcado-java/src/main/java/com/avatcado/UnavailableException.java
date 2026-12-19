package com.avatcado;

import com.avatcado.core.CoreException;

/** API or upstream registry unavailable. No validation decision can be made. */
public final class UnavailableException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    UnavailableException(CoreException source) { super(source); }
}
