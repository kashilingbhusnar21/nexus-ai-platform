package com.nexusai.platform.exception;

public class SwExternalServiceException extends SwBpmJsonApiException {

    public SwExternalServiceException(String message) {
        super(ErrorCode.EXTERNAL_SERVICE_FAILURE, message);
    }

    public SwExternalServiceException(String message, Throwable cause) {
        super(ErrorCode.EXTERNAL_SERVICE_FAILURE, message, cause);
    }

    public SwExternalServiceException(Throwable cause) {
        super(ErrorCode.EXTERNAL_SERVICE_FAILURE, cause);
    }

    public SwExternalServiceException(String message, Throwable cause,
                                       boolean enableSuppression, boolean writableStackTrace) {
        super(ErrorCode.EXTERNAL_SERVICE_FAILURE, message, cause, enableSuppression, writableStackTrace);
    }
}
