package com.nexusai.platform.exception;

public class SwConflictException extends SwBpmJsonApiException {

    public SwConflictException(String message) {
        super(ErrorCode.CONFLICT, message);
    }

    public SwConflictException(String message, Throwable cause) {
        super(ErrorCode.CONFLICT, message, cause);
    }

    public SwConflictException(Throwable cause) {
        super(ErrorCode.CONFLICT, cause);
    }

    public SwConflictException(String message, Throwable cause,
                                boolean enableSuppression, boolean writableStackTrace) {
        super(ErrorCode.CONFLICT, message, cause, enableSuppression, writableStackTrace);
    }
}
