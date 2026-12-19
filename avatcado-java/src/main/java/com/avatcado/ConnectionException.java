package com.avatcado;

import com.avatcado.core.CoreException;

/** Network or deadline failure. A submitted write may already have taken effect. */
public final class ConnectionException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    ConnectionException(CoreException source) { super(source); }
}
