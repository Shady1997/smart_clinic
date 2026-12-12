package com.smartclinic.common.api;

import com.smartclinic.common.web.RequestIdFilter;
import org.slf4j.MDC;

/** Uniform envelope required by the blueprint (section 7). */
public record ApiResponse<T>(boolean success, T data, ApiErrorBody error, Meta meta) {

    public record ApiErrorBody(String code, String message, Object details) {}
    public record Meta(String requestId) {}

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, new Meta(MDC.get(RequestIdFilter.MDC_KEY)));
    }

    public static ApiResponse<Void> error(String code, String message, Object details) {
        return new ApiResponse<>(false, null, new ApiErrorBody(code, ServerMessages.localize(code, message, details), details),
                new Meta(MDC.get(RequestIdFilter.MDC_KEY)));
    }
}
