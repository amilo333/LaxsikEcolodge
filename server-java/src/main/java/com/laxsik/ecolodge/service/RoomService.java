package com.laxsik.ecolodge.service;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.laxsik.ecolodge.dto.AvailableRoomsResponse;
import com.laxsik.ecolodge.dto.PaginatedResponse;
import com.laxsik.ecolodge.dto.Pagination;
import com.laxsik.ecolodge.exception.ResourceNotFoundException;
import com.laxsik.ecolodge.exception.RoomAvailabilityException;
import com.laxsik.ecolodge.model.Booking;
import com.laxsik.ecolodge.model.Room;
import com.mongodb.client.result.UpdateResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

@Service
public class RoomService {

    private static final List<String> UNPAID_PAYMENT_STATUSES = List.of("unpaid", "pending", "failed");

    private final MongoTemplate mongoTemplate;
    private final RoomFilterBuilder roomFilterBuilder;
    private final long bookingHoldMinutes;

    public RoomService(
            MongoTemplate mongoTemplate,
            RoomFilterBuilder roomFilterBuilder,
            @Value("${laxsik.booking-hold-minutes}") long bookingHoldMinutes
    ) {
        this.mongoTemplate = mongoTemplate;
        this.roomFilterBuilder = roomFilterBuilder;
        this.bookingHoldMinutes = bookingHoldMinutes > 0 ? bookingHoldMinutes : 15;
    }

    public PaginatedResponse<List<Room>> findAll(Map<String, String> params) {
        PageOptions options = parsePageOptions(params);
        Criteria criteria = roomFilterBuilder.buildListCriteria(params);

        Query query = query(criteria)
                .with(Sort.by(Sort.Direction.DESC, "createdAt"))
                .skip(options.offset())
                .limit(options.limit());
        List<Room> rooms = mongoTemplate.find(query, Room.class);
        long total = mongoTemplate.count(query(criteria), Room.class);

        return new PaginatedResponse<>(
                true,
                "Rooms fetched successfully",
                rooms,
                pagination(options.page(), options.limit(), total)
        );
    }

    public Room findById(String id) {
        Room room;
        try {
            room = mongoTemplate.findById(id, Room.class);
        } catch (IllegalArgumentException exception) {
            room = null;
        }

        if (room == null) {
            throw new ResourceNotFoundException("Room not found");
        }
        return room;
    }

    public AvailableRoomsResponse findAvailable(Map<String, String> params) {
        String checkInValue = params.get("checkInDate");
        String checkOutValue = params.get("checkOutDate");
        if (isBlank(checkInValue) || isBlank(checkOutValue)) {
            throw new RoomAvailabilityException("Check-in and check-out dates are required");
        }

        Instant checkIn = parseDate(checkInValue);
        Instant checkOut = parseDate(checkOutValue);
        if (!checkIn.isBefore(checkOut)) {
            throw new RoomAvailabilityException("Check-out date must be after check-in date");
        }

        Instant today = LocalDate.now(ZoneId.systemDefault()).atStartOfDay(ZoneId.systemDefault()).toInstant();
        if (checkIn.isBefore(today)) {
            throw new RoomAvailabilityException("Check-in date cannot be in the past");
        }

        Integer requestedGuests = optionalPositiveInteger(params.get("guests"));
        Integer requestedRooms = optionalPositiveInteger(params.get("rooms"));
        expireStaleBookingHolds();

        Criteria overlap = new Criteria().andOperator(
                Criteria.where("bookingStatus").in("pending", "confirmed"),
                Criteria.where("checkInDate").lt(checkOut),
                Criteria.where("checkOutDate").gt(checkIn)
        );
        Query bookingQuery = query(overlap);
        bookingQuery.fields().include("bookingItems");
        List<Booking> overlappingBookings = mongoTemplate.find(bookingQuery, Booking.class);
        Map<String, Integer> bookedByRoom = bookedQuantities(overlappingBookings);

        Criteria roomCriteria = roomFilterBuilder.combine(
                Criteria.where("status").is("available"),
                roomFilterBuilder.buildListCriteria(params)
        );
        List<Room> rooms = mongoTemplate.find(
                query(roomCriteria).with(Sort.by(Sort.Direction.ASC, "price")),
                Room.class
        );

        List<Map<String, Object>> availableRooms = new ArrayList<>();
        for (Room room : rooms) {
            int quantity = room.getQuantity() == null ? 0 : room.getQuantity();
            int availableQuantity = quantity - bookedByRoom.getOrDefault(room.getId(), 0);
            int capacity = room.getCapacity() == null ? 0 : room.getCapacity();

            if (availableQuantity <= 0) {
                continue;
            }
            if (requestedRooms != null && availableQuantity < requestedRooms) {
                continue;
            }
            if (requestedGuests != null && capacity * (requestedRooms == null ? 1 : requestedRooms) < requestedGuests) {
                continue;
            }

            Map<String, Object> responseRoom = roomResponse(room);
            responseRoom.put("availableQuantity", availableQuantity);
            availableRooms.add(responseRoom);
        }

        boolean shouldPaginate = params.containsKey("page") || params.containsKey("limit");
        if (!shouldPaginate) {
            return new AvailableRoomsResponse(
                    true,
                    "Get available rooms successfully",
                    availableRooms,
                    null
            );
        }

        PageOptions options = parsePageOptions(params);
        int total = availableRooms.size();
        int start = (int) Math.min(options.offset(), total);
        int end = Math.min(start + options.limit(), total);

        return new AvailableRoomsResponse(
                true,
                "Get available rooms successfully",
                availableRooms.subList(start, end),
                pagination(options.page(), options.limit(), total)
        );
    }

    private void expireStaleBookingHolds() {
        Instant now = Instant.now();
        Instant legacyCutoff = now.minusSeconds(bookingHoldMinutes * 60);
        Criteria stale = new Criteria().andOperator(
                Criteria.where("bookingStatus").is("pending"),
                Criteria.where("paymentStatus").in(UNPAID_PAYMENT_STATUSES),
                new Criteria().orOperator(
                        Criteria.where("holdExpiresAt").lte(now),
                        new Criteria().andOperator(
                                Criteria.where("holdExpiresAt").is(null),
                                Criteria.where("createdAt").lte(legacyCutoff)
                        )
                )
        );
        UpdateResult ignored = mongoTemplate.updateMulti(
                query(stale),
                Update.update("bookingStatus", "cancelled"),
                Booking.class
        );
    }

    private Map<String, Integer> bookedQuantities(List<Booking> bookings) {
        Map<String, Integer> quantities = new HashMap<>();
        for (Booking booking : bookings) {
            if (booking.getBookingItems() == null) {
                continue;
            }
            for (Booking.BookingItem item : booking.getBookingItems()) {
                if (item.getRoomId() == null) {
                    continue;
                }
                quantities.merge(item.getRoomId(), item.getQuantity() == null ? 0 : item.getQuantity(), Integer::sum);
            }
        }
        return quantities;
    }

    private Map<String, Object> roomResponse(Room room) {
        Map<String, Object> response = new LinkedHashMap<>();
        putIfNotNull(response, "_id", room.getId());
        putIfNotNull(response, "title", room.getTitle());
        putIfNotNull(response, "description", room.getDescription());
        putIfNotNull(response, "price", room.getPrice());
        putIfNotNull(response, "thumbnail", room.getThumbnail());
        putIfNotNull(response, "images", room.getImages());
        putIfNotNull(response, "bed", room.getBed());
        putIfNotNull(response, "capacity", room.getCapacity());
        putIfNotNull(response, "area", room.getArea());
        putIfNotNull(response, "bathroom", room.getBathroom());
        putIfNotNull(response, "fireplace", room.getFireplace());
        putIfNotNull(response, "views", room.getViews());
        putIfNotNull(response, "translations", room.getTranslations());
        putIfNotNull(response, "quantity", room.getQuantity());
        putIfNotNull(response, "createdBy", room.getCreatedBy());
        putIfNotNull(response, "updatedBy", room.getUpdatedBy());
        putIfNotNull(response, "status", room.getStatus());
        putIfNotNull(response, "createdAt", room.getCreatedAt());
        putIfNotNull(response, "updatedAt", room.getUpdatedAt());
        putIfNotNull(response, "__v", room.getVersion());
        return response;
    }

    private void putIfNotNull(Map<String, Object> target, String key, Object value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private Instant parseDate(String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeException ignored) {
            // Continue with the formats used by the Next.js date picker.
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeException ignored) {
            // Continue with a date-only ISO value.
        }
        try {
            return LocalDate.parse(value).atStartOfDay().toInstant(ZoneOffset.UTC);
        } catch (DateTimeException exception) {
            throw new RoomAvailabilityException("Invalid date");
        }
    }

    private Integer optionalPositiveInteger(String value) {
        if (isBlank(value)) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < 1) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new RoomAvailabilityException("Guests and rooms must be positive whole numbers");
        }
    }

    private int positiveInteger(String value, int fallback) {
        if (isBlank(value)) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private PageOptions parsePageOptions(Map<String, String> params) {
        int page = positiveInteger(params.get("page"), 1);
        int limit = Math.min(positiveInteger(params.get("limit"), 10), 100);
        return new PageOptions(page, limit);
    }

    private Pagination pagination(int page, int limit, long total) {
        int totalPages = Math.max(1, (int) Math.ceil((double) total / limit));
        return new Pagination(page, limit, total, totalPages);
    }

    private Query query(Criteria criteria) {
        return criteria == null || criteria.getCriteriaObject().isEmpty()
                ? new Query()
                : Query.query(criteria);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record PageOptions(int page, int limit) {

        private long offset() {
            return (long) (page - 1) * limit;
        }
    }
}
