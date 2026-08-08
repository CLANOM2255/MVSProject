package com.mvs.messenger.util;

/**
 * Minimal success-or-failure wrapper so error handling does not leak
 * into every layer of the UI.
 */
public class ApiResult<T> {

    private final T data;
    private final String errorMessage;

    private ApiResult(T data, String errorMessage) {
        this.data = data;
        this.errorMessage = errorMessage;
    }

    public static <T> ApiResult<T> success(T data) {
        return new ApiResult<>(data, null);
    }

    public static <T> ApiResult<T> error(String message) {
        return new ApiResult<>(null, message);
    }

    public boolean isSuccess() { return errorMessage == null; }
    public T getData() { return data; }
    public String getErrorMessage() { return errorMessage; }
}
