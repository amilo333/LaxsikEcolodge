package com.laxsik.ecolodge.controller;

import java.util.List;
import java.util.Map;

import com.laxsik.ecolodge.dto.AvailableRoomsResponse;
import com.laxsik.ecolodge.dto.PaginatedResponse;
import com.laxsik.ecolodge.dto.RoomDetailResponse;
import com.laxsik.ecolodge.model.Room;
import com.laxsik.ecolodge.service.RoomService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rooms")
public class RoomController {

    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    @GetMapping
    public PaginatedResponse<List<Room>> findAll(@RequestParam Map<String, String> params) {
        return roomService.findAll(params);
    }

    @GetMapping("/available")
    public AvailableRoomsResponse findAvailable(@RequestParam Map<String, String> params) {
        return roomService.findAvailable(params);
    }

    @GetMapping("/{id}")
    public RoomDetailResponse findById(@PathVariable String id) {
        return new RoomDetailResponse(true, roomService.findById(id));
    }
}
