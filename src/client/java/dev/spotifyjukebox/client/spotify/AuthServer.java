package dev.spotifyjukebox.client.spotify;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Tiny local web server that receives Spotify's login redirect. */
final class AuthServer {
    static final int PORT = 25588;
    static final String REDIRECT_URI = "http://127.0.0.1:" + PORT + "/callback";

    private static HttpServer running;

    /** Completes with the authorization code, or fails with a readable message. */
    static synchronized CompletableFuture<String> awaitCode(String expectedState) throws IOException {
        if (running != null) running.stop(0);
        CompletableFuture<String> result = new CompletableFuture<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        running = server;
        server.setExecutor(Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "spotify-jukebox-login");
            t.setDaemon(true);
            return t;
        }));
        server.createContext("/callback", ex -> {
            Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
            boolean ok = q.containsKey("code") && expectedState.equals(q.get("state"));
            String html = ok
                    ? "<h2>Pronto! Pode voltar para o Minecraft.</h2>"
                    : "<h2>O login n&atilde;o deu certo (" + escape(q.getOrDefault("error", "estado inv&aacute;lido")) + "). Tente de novo pelo jogo.</h2>";
            byte[] body = ("<!doctype html><meta charset=utf-8><body style='font-family:sans-serif;text-align:center;margin-top:15%'>" + html).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(body); }
            if (ok) result.complete(q.get("code"));
            else result.completeExceptionally(new IllegalStateException("Login recusado: " + q.getOrDefault("error", "estado inválido")));
            stopLater(server);
        });
        server.start();
        // give up after 5 minutes
        result.orTimeout(5, TimeUnit.MINUTES).whenComplete((c, e) -> stopLater(server));
        return result;
    }

    private static void stopLater(HttpServer server) {
        new Thread(() -> {
            try { Thread.sleep(500); } catch (InterruptedException ignored) { }
            server.stop(0);
            synchronized (AuthServer.class) { if (running == server) running = null; }
        }, "spotify-jukebox-login-stop").start();
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            if (i > 0) m.put(URLDecoder.decode(part.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
