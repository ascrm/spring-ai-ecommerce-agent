package com.agent.service.common;

/**
 * 统一 REST 接口返回体封装（code=0 表示成功）
 */
public record ApiResponse<T>(
        int code,
        String message,
        T data
) {
    /**
     * 构造成功响应（默认提示 ok）
     */
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "ok", data);
    }

    /**
     * 构造带自定义提示语的成功响应
     */
    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(0, message, data);
    }

    /**
     * 构造失败响应
     */
    public static <T> ApiResponse<T> fail(int code, String message) {
        return new ApiResponse<>(code, message, null);
    }
}
