package com.tradelink.ordermanager.http;

public final class ApiError extends RuntimeException {
    private final int statusCode;

    public ApiError(int statusCode, String message) {
        super(message);
        this.statusCode = statusCode;
    }

    public int statusCode() {
        return statusCode;
    }
}
