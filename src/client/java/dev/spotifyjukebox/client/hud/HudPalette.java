package dev.spotifyjukebox.client.hud;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * HUD colors, saved in the config as "#AARRGGBB" (AA = opacity: 00 invisible, FF solid).
 */
public final class HudPalette {
    public enum Slot {
        BG("Fundo"), TITLE("Título"), ARTIST("Artista"), TIME("Tempo"),
        ACCENT_FROM("Destaque 1"), ACCENT_TO("Destaque 2"), TRACK("Barra");

        public final String label;

        Slot(String label) { this.label = label; }
    }

    public String bg = "#E6140C22";
    public String title = "#FFF5F0FF";
    public String artist = "#FFC4B5FD";
    public String time = "#FF9A88C4";
    public String accentFrom = "#FF7C3AED";
    public String accentTo = "#FFE879F9";
    public String track = "#33FFFFFF";

    public static final Map<String, HudPalette> PRESETS = new LinkedHashMap<>();

    static {
        PRESETS.put("Roxo", new HudPalette());
        PRESETS.put("Azul", of("E60B1426", "FFF0F6FF", "FF93C5FD", "FF7C93B8", "FF2563EB", "FF22D3EE", "33FFFFFF"));
        PRESETS.put("Verde", of("E60A1A12", "FFF0FFF4", "FF86EFAC", "FF7FA88E", "FF16A34A", "FFA3E635", "33FFFFFF"));
        PRESETS.put("Rosa", of("E6240B1A", "FFFFF0F7", "FFF9A8D4", "FFC48AA8", "FFDB2777", "FFFDA4AF", "33FFFFFF"));
        PRESETS.put("Laranja", of("E6241208", "FFFFF7ED", "FFFDBA74", "FFC49A78", "FFEA580C", "FFFACC15", "33FFFFFF"));
        PRESETS.put("Escuro", of("D9000000", "FFFFFFFF", "FFBBBBBB", "FF888888", "FFFFFFFF", "FFFFFFFF", "33FFFFFF"));
        PRESETS.put("Vidro", of("4D000000", "FFFFFFFF", "E6FFFFFF", "B3FFFFFF", "FFFFFFFF", "FFC4B5FD", "40FFFFFF"));
    }

    private static HudPalette of(String bg, String title, String artist, String time, String from, String to, String track) {
        HudPalette p = new HudPalette();
        p.bg = "#" + bg;
        p.title = "#" + title;
        p.artist = "#" + artist;
        p.time = "#" + time;
        p.accentFrom = "#" + from;
        p.accentTo = "#" + to;
        p.track = "#" + track;
        return p;
    }

    public HudPalette copy() {
        return of(bg.substring(1), title.substring(1), artist.substring(1), time.substring(1),
                accentFrom.substring(1), accentTo.substring(1), track.substring(1));
    }

    public void setFrom(HudPalette o) {
        bg = o.bg; title = o.title; artist = o.artist; time = o.time;
        accentFrom = o.accentFrom; accentTo = o.accentTo; track = o.track;
    }

    public int get(Slot s) {
        HudPalette def = PRESETS.get("Roxo");
        return switch (s) {
            case BG -> parse(bg, def.bg);
            case TITLE -> parse(title, def.title);
            case ARTIST -> parse(artist, def.artist);
            case TIME -> parse(time, def.time);
            case ACCENT_FROM -> parse(accentFrom, def.accentFrom);
            case ACCENT_TO -> parse(accentTo, def.accentTo);
            case TRACK -> parse(track, def.track);
        };
    }

    public void set(Slot s, int argb) {
        String v = format(argb);
        switch (s) {
            case BG -> bg = v;
            case TITLE -> title = v;
            case ARTIST -> artist = v;
            case TIME -> time = v;
            case ACCENT_FROM -> accentFrom = v;
            case ACCENT_TO -> accentTo = v;
            case TRACK -> track = v;
        }
    }

    public static String format(int argb) {
        return String.format(Locale.ROOT, "#%08X", argb);
    }

    /** Accepts #RRGGBB (solid) or #AARRGGBB; returns null when invalid. */
    public static Integer tryParse(String s) {
        if (s == null) return null;
        String h = s.trim();
        if (h.startsWith("#")) h = h.substring(1);
        if (!h.matches("[0-9a-fA-F]{6}|[0-9a-fA-F]{8}")) return null;
        long v = Long.parseLong(h, 16);
        return h.length() == 6 ? (int) (0xFF000000L | v) : (int) v;
    }

    private static int parse(String s, String fallback) {
        Integer v = tryParse(s);
        return v != null ? v : tryParse(fallback);
    }
}
