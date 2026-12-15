package com.laxsik.ecolodge.dto;

import java.util.List;
import java.util.Map;

public record AvailableRoomsResponse(
        boolean success,
        String message,
        List<Map<String, Object>> data,
        Pagination pagination
) {
}
