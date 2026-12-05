package dev.spotifyjukebox.core;

import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;

class SpotifyLinkTest {
    @Test void trackUrlWithQuery() {
        assertEquals(Optional.of("spotify:track:abc123"), SpotifyLink.toUri("https://open.spotify.com/track/abc123?si=xyz"));
    }
    @Test void localizedPlaylistUrl() {
        assertEquals(Optional.of("spotify:playlist:P1"), SpotifyLink.toUri("  https://open.spotify.com/intl-pt/playlist/P1 "));
    }
    @Test void uriUnchanged() {
        assertEquals(Optional.of("spotify:album:A9"), SpotifyLink.toUri("spotify:album:A9"));
    }
    @Test void garbageRejected() {
        assertTrue(SpotifyLink.toUri("hello").isEmpty());
        assertTrue(SpotifyLink.toUri("https://youtube.com/watch?v=1").isEmpty());
        assertTrue(SpotifyLink.toUri(null).isEmpty());
    }
    @Test void isTrack() {
        assertTrue(SpotifyLink.isTrack("spotify:track:x"));
        assertFalse(SpotifyLink.isTrack("spotify:playlist:x"));
    }
}
