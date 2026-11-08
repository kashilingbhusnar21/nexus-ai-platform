package com.nexusai.platform.exception;

import lombok.Getter;

@Getter
public abstract class SwBpmJsonApiException extends RuntimeException {

    private final ErrorCode code;

    public SwBpmJsonApiException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public SwBpmJsonApiException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public SwBpmJsonApiException(ErrorCode code, Throwable cause) {
        super(cause);
        this.code = code;
    }

    public SwBpmJsonApiException(ErrorCode code, String message, Throwable cause,
                                  boolean enableSuppression, boolean writableStackTrace) {
        super(message, cause, enableSuppression, writableStackTrace);
        this.code = code;
    }
}
