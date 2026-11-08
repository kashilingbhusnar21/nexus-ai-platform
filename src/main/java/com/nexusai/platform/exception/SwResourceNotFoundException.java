package com.nexusai.platform.exception;

public class SwResourceNotFoundException extends SwBpmJsonApiException {

    public SwResourceNotFoundException(String message) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message);
    }

    public SwResourceNotFoundException(String message, Throwable cause) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message, cause);
    }

    public SwResourceNotFoundException(Throwable cause) {
        super(ErrorCode.RESOURCE_NOT_FOUND, cause);
    }

    public SwResourceNotFoundException(String message, Throwable cause,
                                        boolean enableSuppression, boolean writableStackTrace) {
        super(ErrorCode.RESOURCE_NOT_FOUND, message, cause, enableSuppression, writableStackTrace);
    }
}
