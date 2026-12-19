package com.avatcado;

/** Missing, invalid or expired signature or malformed signed event. */
public final class WebhookVerificationException extends AvatcadoException {
    private static final long serialVersionUID = 1L;

    WebhookVerificationException() { super("invalid_webhook"); }
}
