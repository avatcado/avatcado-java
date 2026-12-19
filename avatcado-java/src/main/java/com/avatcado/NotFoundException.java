package com.avatcado;

import com.avatcado.core.CoreException;

/** Resource absent or inaccessible to this account. */
public final class NotFoundException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    NotFoundException(CoreException source) { super(source); }
}
