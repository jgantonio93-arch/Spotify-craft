package dev.spotifyjukebox.core;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VolumeCurveTest {
    @Test void curve() {
        assertEquals(100, VolumeCurve.percentAt(0));
        assertEquals(100, VolumeCurve.percentAt(4));
        assertEquals(50, VolumeCurve.percentAt(34));
        assertEquals(0, VolumeCurve.percentAt(64));
        assertEquals(0, VolumeCurve.percentAt(100));
    }
    @Test void scaledByMax() {
        assertEquals(40, VolumeCurve.percentAt(34, 80));
        assertEquals(80, VolumeCurve.percentAt(2, 80));
    }
}
