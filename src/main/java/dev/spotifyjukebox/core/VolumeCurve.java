package dev.spotifyjukebox.core;

/** Volume by distance to the jukebox: full up to 4 blocks, silent at 64. */
public final class VolumeCurve {
    public static final double FULL_UNTIL = 4.0;
    public static final double SILENT_AT = 64.0;

    private VolumeCurve() {}

    public static int percentAt(double distance) {
        return percentAt(distance, 100);
    }

    public static int percentAt(double distance, int max) {
        if (distance <= FULL_UNTIL) return max;
        if (distance >= SILENT_AT) return 0;
        double f = (SILENT_AT - distance) / (SILENT_AT - FULL_UNTIL);
        return (int) Math.round(max * f);
    }
}
