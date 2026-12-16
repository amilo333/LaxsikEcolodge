package com.laxsik.ecolodge.service;

import java.util.Map;

import com.laxsik.ecolodge.exception.RoomFilterException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class RoomFilterBuilderTest {

    private final RoomFilterBuilder builder = new RoomFilterBuilder();

    public static void main(String[] args) {
        RoomFilterBuilderTest test = new RoomFilterBuilderTest();
        test.acceptsSupportedRoomFilters();
        test.acceptsSearchInsideListFilters();
        test.rejectsAnInvertedRange();
        test.rejectsFractionalCapacity();
        System.out.println("RoomFilterBuilder tests passed");
    }

    @Test
    void acceptsSearchInsideListFilters() {
        assertFalse(builder.buildListCriteria(Map.of(
                "search", "mountain view",
                "minCapacity", "2"
        )).getCriteriaObject().isEmpty());
    }

    @Test
    void acceptsSupportedRoomFilters() {
        assertDoesNotThrow(() -> builder.build(Map.of(
                "minPrice", "100",
                "maxPrice", "500",
                "minCapacity", "2",
                "bed", "double",
                "hasFireplace", "true"
        )));
    }

    @Test
    void rejectsAnInvertedRange() {
        RoomFilterException error = assertThrows(
                RoomFilterException.class,
                () -> builder.build(Map.of("minPrice", "500", "maxPrice", "100"))
        );

        assertEquals("Invalid room filter range", error.getMessage());
    }

    @Test
    void rejectsFractionalCapacity() {
        RoomFilterException error = assertThrows(
                RoomFilterException.class,
                () -> builder.build(Map.of("minCapacity", "1.5"))
        );

        assertEquals("Invalid room capacity", error.getMessage());
    }
}
