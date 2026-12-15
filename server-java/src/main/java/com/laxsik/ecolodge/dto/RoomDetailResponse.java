package com.laxsik.ecolodge.dto;

import com.laxsik.ecolodge.model.Room;

public record RoomDetailResponse(boolean success, Room room) {
}
