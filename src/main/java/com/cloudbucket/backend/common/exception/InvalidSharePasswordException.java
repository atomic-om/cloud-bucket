package com.cloudbucket.backend.common.exception;

import java.io.Serial;

public class InvalidSharePasswordException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    public InvalidSharePasswordException(String message) {
        super(message);
    }
}
