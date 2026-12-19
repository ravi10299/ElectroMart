package com.electromart.common.response;

public record ApiResponse<T>(
        boolean success,
        String message,
        T data
) {

    public static <T> ApiResponse<T> ok(
            String message, T data) {

        return new ApiResponse<>(true, message, data);
    }

    public static ApiResponse<Void> failure(String message) {

        return new ApiResponse<>(false, message, null);
    }
}