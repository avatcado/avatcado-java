package com.avatcado;

import com.avatcado.core.CoreException;

/** API key missing or rejected. */
public final class AuthenticationException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    AuthenticationException(CoreException source) { super(source); }
}
