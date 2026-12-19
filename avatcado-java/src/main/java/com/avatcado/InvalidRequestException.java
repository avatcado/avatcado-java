package com.avatcado;

import com.avatcado.core.CoreException;

/** Invalid input, including a malformed VAT or EORI number. */
public final class InvalidRequestException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    InvalidRequestException(CoreException source) { super(source); }
}
