package dev.spotifyjukebox.core;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converts Spotify share links into spotify: URIs. */
public final class SpotifyLink {
    private static final Pattern URI = Pattern.compile("^spotify:(track|album|playlist|artist):[A-Za-z0-9]+$");
    private static final Pattern URL = Pattern.compile(
            "^https?://open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(track|album|playlist|artist)/([A-Za-z0-9]+)(?:[/?#].*)?$");

    private SpotifyLink() {}

    public static Optional<String> toUri(String input) {
        if (input == null) return Optional.empty();
        String s = input.trim();
        if (URI.matcher(s).matches()) return Optional.of(s);
        Matcher m = URL.matcher(s);
        if (m.matches()) return Optional.of("spotify:" + m.group(1) + ":" + m.group(2));
        return Optional.empty();
    }

    public static boolean isTrack(String uri) {
        return uri != null && uri.startsWith("spotify:track:");
    }
}
