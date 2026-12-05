# Spotify Jukebox Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fabric mod that plays the player's Spotify from a Jukebox (distance volume) or globally, controlled in-game.

**Architecture:** Pure-Java core (`core/`: link parsing, volume curve, PKCE, config) unit-tested with JUnit; a thin Spotify Web API client over `java.net.http`; Minecraft glue (item, command, mixins on `ClientLevel#levelEvent` and `MusicManager#tick`, screen, keybind). The disc uses a silent, very long data-driven `jukebox_song` so vanilla handles insert/eject.

**Tech Stack:** Java 21, Fabric Loom, Fabric API, Mojang mappings, Gson (bundled), JUnit 5. Build in GitHub Actions (local sandbox cannot reach Fabric/Maven).

**Spec:** `docs/superpowers/specs/2026-12-05-spotify-jukebox-design.md`

## Global Constraints

- Minecraft 1.21.11, Fabric; `fabric.mod.json` depends on `minecraft: ">=1.21.11 <1.22"` (claim only what CI proves).
- Mod id `spotify_jukebox`; package `dev.spotifyjukebox`.
- Redirect URI exactly `http://127.0.0.1:25588/callback`; scopes `user-read-playback-state user-modify-playback-state playlist-read-private`.
- Volume API calls: at most 1/s, only when change ≥ 5 points.
- Distance curve: 100 at ≤ 4 blocks, linear to 0 at 64 blocks.
- No librespot / audio extraction.
- UI text in Portuguese (pt_br) with en_us fallback.

## Review Focus

1. No active Spotify device (app closed) → clear chat message "Abra o Spotify", no crash.
2. Expired access token mid-session → auto refresh, retry once.
3. Invalid link in `/spotify disco` → error message, disc unchanged.
4. Leaving the world while a jukebox plays → Spotify paused, volume restored to user's previous value.
5. Network calls never on the render/game thread (all async).

---

### Task 1: Project scaffold + CI build

**Files:** `build.gradle`, `settings.gradle`, `gradle.properties`, `gradle/wrapper/*`, `.github/workflows/build.yml`, `src/main/resources/fabric.mod.json`, `src/main/java/dev/spotifyjukebox/SpotifyJukebox.java`, `src/client/java/dev/spotifyjukebox/client/SpotifyJukeboxClient.java`
- [ ] Workflow builds with JDK 21, runs `./gradlew build`, uploads `build/libs/*.jar`.
- [ ] Verify: Actions run green, jar artifact present. Commit.

### Task 2: Core logic (TDD)

**Files:** `src/main/java/dev/spotifyjukebox/core/{SpotifyLink,VolumeCurve,Pkce}.java`, tests in `src/test/java/...`
**Produces:** `Optional<String> SpotifyLink.toUri(String input)`; `int VolumeCurve.percentAt(double distance)`; `Pkce.verifier()`, `Pkce.challenge(String)`.
- [ ] Tests: `https://open.spotify.com/track/abc?si=x` → `spotify:track:abc`; `.../intl-pt/playlist/P1` → `spotify:playlist:P1`; `spotify:album:A` unchanged; `hello` → empty. `percentAt(0)=100, (4)=100, (34)=50, (64)=0, (100)=0`. Challenge of RFC 7636 verifier `dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk` = `E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM`.
- [ ] CI green. Commit.

### Task 3: Spotify client + login

**Files:** `client/spotify/{SpotifyApi,AuthServer,ClientConfig}.java`
**Produces:** `SpotifyApi.play(String uriOrNull)`, `pause()`, `next()`, `previous()`, `setVolume(int)`, `CompletableFuture<Integer> currentVolume()`, `CompletableFuture<List<Playlist>> playlists()`, `login()`; config `config/spotify_jukebox.json` {clientId, refreshToken, mode, selectedPlaylist}.
- [ ] Handles Review Focus 1, 2, 5. Commit.

### Task 4: Disc, song, command

**Files:** `ModItems.java`, `SpotifyCommand.java`, `data/spotify_jukebox/jukebox_song/spotify.json`, recipe, lang, item model/texture, `assets/.../sounds.json` (silent event).
- [ ] `/spotify disco <link>` stores URI in `CUSTOM_DATA` key `spotify_uri` + lore; Review Focus 3. Commit.

### Task 5: Playback controller + mixins

**Files:** `client/PlaybackController.java`, `mixin/client/{ClientLevelMixin,MusicManagerMixin}.java`
- [ ] Level event 1010 with our song → read URI from integrated-server block entity (fallback selected playlist) → play; 1011 / world leave → pause + restore volume (Review Focus 4). Tick: jukebox mode applies `VolumeCurve`; global mode volume = saved value, vanilla music cancelled. Commit.

### Task 6: Control screen + keybind (J) + README in Portuguese

- [ ] Buttons: Login, ⏯, ⏮, ⏭, Modo: Jukebox/Global, playlist list, Client ID field. README with Spotify Developer setup steps. Commit.

### Task 7: Verification

- [ ] CI green with tests; inspect jar contents; independent review of the branch.
