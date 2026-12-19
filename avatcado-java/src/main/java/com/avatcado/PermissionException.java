package com.avatcado;

import com.avatcado.core.CoreException;

/** This plan, account or test key cannot use the requested feature. */
public final class PermissionException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    PermissionException(CoreException source) { super(source); }
}
