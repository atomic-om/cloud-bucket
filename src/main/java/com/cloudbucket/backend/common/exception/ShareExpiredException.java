package com.cloudbucket.backend.common.exception;

import java.io.Serial;

public class ShareExpiredException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    public ShareExpiredException(String message) {
        super(message);
    }
}
