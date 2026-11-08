package com.nexusai.platform.exception;

public class SwUnauthorizedException extends SwBpmJsonApiException {

    public SwUnauthorizedException(String message) {
        super(ErrorCode.AUTHENTICATION_FAILURE, message);
    }

    public SwUnauthorizedException(String message, Throwable cause) {
        super(ErrorCode.AUTHENTICATION_FAILURE, message, cause);
    }

    public SwUnauthorizedException(Throwable cause) {
        super(ErrorCode.AUTHENTICATION_FAILURE, cause);
    }

    public SwUnauthorizedException(String message, Throwable cause,
                                    boolean enableSuppression, boolean writableStackTrace) {
        super(ErrorCode.AUTHENTICATION_FAILURE, message, cause, enableSuppression, writableStackTrace);
    }
}
