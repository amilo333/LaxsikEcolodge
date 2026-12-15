package com.laxsik.ecolodge.dto;

public record PaginatedResponse<T>(
        boolean success,
        String message,
        T data,
        Pagination pagination
) {
}
