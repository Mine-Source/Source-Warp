package dev.sourcewarp.rtp;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RtpServiceTest {
    @Test void pickPointRespectsTheConfiguredAnnulus() {
        int[] center = RtpService.pickPoint(0, 0, 0, 100, 0, 0);
        assertArrayEquals(new int[]{0, 0}, center);

        int[] edge = RtpService.pickPoint(0, 0, 100, 100, 0.5, 0);
        assertArrayEquals(new int[]{100, 0}, edge);

        int[] middle = RtpService.pickPoint(500, -200, 0, 100, 0.25, 0);
        double dx = middle[0] - 500;
        double dz = middle[1] + 200;
        assertTrue(Math.sqrt(dx * dx + dz * dz) <= 51.0);
    }

    @Test void pickPointHandlesNonZeroCenterAndMinimumRadius() {
        int[] point = RtpService.pickPoint(1000, -1000, 50, 100, 0, 0);
        assertArrayEquals(new int[]{1050, -1000}, point);
    }
}
