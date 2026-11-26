package dev.sourcetravel.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PlaceTest {

    @Test
    void encodeAndDecodeRoundTrip() {
        Place original = new Place("world_nether", 10.5, 64.0, -3.25, 90.0f, -15.5f);
        assertEquals(original, Place.decode(original.encode()).orElseThrow());
    }

    @Test
    void rejectsMalformedText() {
        assertTrue(Place.decode(null).isEmpty());
        assertTrue(Place.decode("basura").isEmpty());
        assertTrue(Place.decode("world;x;1;2;3;4").isEmpty());
        assertTrue(Place.decode("world;1;NaN;2;0;0").isEmpty());
    }

    @Test
    void rejectsOutOfRangeCoordinates() {
        assertTrue(Place.decode("world;1;99999;2;0;0").isEmpty());
    }
}
