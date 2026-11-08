package com.nexusai.platform.exception;

public class SwValidationException extends SwBpmJsonApiException {

    public SwValidationException(String message) {
        super(ErrorCode.VALIDATION_ERROR, message);
    }

    public SwValidationException(String message, Throwable cause) {
        super(ErrorCode.VALIDATION_ERROR, message, cause);
    }

    public SwValidationException(Throwable cause) {
        super(ErrorCode.VALIDATION_ERROR, cause);
    }

    public SwValidationException(String message, Throwable cause,
                                  boolean enableSuppression, boolean writableStackTrace) {
        super(ErrorCode.VALIDATION_ERROR, message, cause, enableSuppression, writableStackTrace);
    }
}
