package com.cloudbucket.backend.common.exception;

import java.io.Serial;

public class StorageQuotaExceededException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    public StorageQuotaExceededException(String message) {
        super(message);
    }
}
