package dev.spotifyjukebox.client.spotify;

import com.sun.net.httpserver.HttpExchange;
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
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Tiny local web server for the login, all in the browser:
 * "/" shows the setup page where the player pastes the Client ID,
 * "/start" sends them to Spotify's login, "/callback" receives Spotify's answer.
 */
final class AuthServer {
    static final int PORT = 25588;
    static final String HOME_URL = "http://127.0.0.1:" + PORT + "/";
    static final String REDIRECT_URI = "http://127.0.0.1:" + PORT + "/callback";
    private static final Pattern CLIENT_ID = Pattern.compile("[A-Za-z0-9]{16,64}");

    /** What the browser login produced. */
    record Result(String code, String clientId) {}

    private static HttpServer running;

    /**
     * Starts the server. {@code authorizeUrl} builds Spotify's login URL for a Client ID.
     * Completes with the code and the Client ID used, or fails with a readable message.
     */
    static synchronized CompletableFuture<Result> start(String savedClientId, String expectedState,
                                                        Function<String, String> authorizeUrl) throws IOException {
        if (running != null) running.stop(0);
        CompletableFuture<Result> result = new CompletableFuture<>();
        String[] chosenId = {savedClientId == null ? "" : savedClientId.trim()};
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        running = server;
        server.setExecutor(Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "spotify-jukebox-login");
            t.setDaemon(true);
            return t;
        }));

        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
            switch (path) {
                case "/" -> send(ex, 200, setupPage(chosenId[0], null));
                case "/start" -> {
                    String id = q.getOrDefault("client_id", "").trim();
                    if (!CLIENT_ID.matcher(id).matches()) {
                        send(ex, 200, setupPage(id, "Esse Client ID não parece certo. Ele tem 32 letras e números, sem espaços."));
                        return;
                    }
                    chosenId[0] = id;
                    ex.getResponseHeaders().add("Location", authorizeUrl.apply(id));
                    ex.sendResponseHeaders(302, -1);
                    ex.close();
                }
                case "/callback" -> {
                    boolean ok = q.containsKey("code") && expectedState.equals(q.get("state"));
                    if (ok) {
                        send(ex, 200, page("Pronto!", "<p class=big>Você entrou no Spotify. Pode fechar esta aba e voltar para o Minecraft.</p>"));
                        result.complete(new Result(q.get("code"), chosenId[0]));
                        stopLater(server);
                    } else {
                        String err = q.getOrDefault("error", "resposta inválida");
                        String msg = "access_denied".equals(err) ? "Você não autorizou o acesso." : "O Spotify respondeu: " + esc(err) + ".";
                        send(ex, 200, page("O login não deu certo", "<p>" + msg + "</p><p><a class=btn href='/'>Tentar de novo</a></p>"));
                    }
                }
                default -> send(ex, 404, page("Página não encontrada", "<p><a class=btn href='/'>Voltar</a></p>"));
            }
        });
        server.start();
        // give up after 10 minutes
        result.orTimeout(10, TimeUnit.MINUTES).whenComplete((c, e) -> stopLater(server));
        return result;
    }

    private static String setupPage(String clientId, String error) {
        String body = """
                <ol>
                  <li>Abra o <a href="https://developer.spotify.com/dashboard" target="_blank">painel de desenvolvedor do Spotify</a> e entre com a sua conta.</li>
                  <li>Clique em <b>Create app</b>. Nome e descrição podem ser qualquer coisa.</li>
                  <li>Em <b>Redirect URIs</b>, cole este endereço e clique em <b>Add</b>:
                    <div class=copy><code id=uri>%s</code><button type=button onclick="navigator.clipboard.writeText(document.getElementById('uri').textContent);this.textContent='Copiado!'">Copiar</button></div></li>
                  <li>Marque <b>Web API</b>, aceite os termos e clique em <b>Save</b>.</li>
                  <li>Abra o app, vá em <b>Settings</b>, copie o <b>Client ID</b> e cole aqui embaixo:</li>
                </ol>
                %s
                <form action="/start" method="get">
                  <input name="client_id" value="%s" placeholder="Cole o Client ID aqui" autocomplete="off" spellcheck="false" autofocus required>
                  <button class=btn type=submit>Continuar para o Spotify</button>
                </form>
                <p class=small>%sSe o Spotify mostrar <i>INVALID_CLIENT</i>, confira o Client ID e o endereço do passo 3 e volte para esta página.<br>
                Precisa de Spotify Premium. Até 5 amigos podem usar o mesmo app: adicione o e-mail deles em <b>User Management</b>.</p>
                """.formatted(REDIRECT_URI, error == null ? "" : "<p class=err>" + esc(error) + "</p>", esc(clientId),
                clientId.isBlank() ? "" : "Já fez isso antes? O seu Client ID já está preenchido: é só clicar em continuar.<br>");
        return page("Entrar no Spotify", body);
    }

    private static String page(String title, String body) {
        return """
                <!doctype html><html lang=pt-br><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">
                <title>Spotify Jukebox</title>
                <style>
                  body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#0f0a1a;color:#ede9fe;font:16px/1.5 system-ui,sans-serif}
                  main{max-width:560px;margin:24px;padding:28px 32px;background:#1a1029;border:1px solid #3b2463;border-radius:14px}
                  h1{margin:0 0 4px;font-size:22px} .tag{color:#a78bfa;font-size:13px;margin-bottom:18px}
                  a{color:#c4b5fd} ol{padding-left:20px} li{margin:8px 0}
                  code{background:#0f0a1a;padding:4px 8px;border-radius:6px;color:#e9d5ff}
                  .copy{display:flex;gap:8px;align-items:center;margin-top:6px}
                  .copy button{background:#2e1d4d;color:#ede9fe;border:1px solid #4c2f80;border-radius:6px;padding:4px 10px;cursor:pointer}
                  form{display:flex;flex-direction:column;gap:10px;margin:16px 0}
                  input{background:#0f0a1a;color:#fff;border:1px solid #4c2f80;border-radius:8px;padding:10px 12px;font:15px monospace}
                  input:focus{outline:2px solid #a855f7}
                  .btn{display:inline-block;background:linear-gradient(90deg,#7c3aed,#c026d3);color:#fff;border:0;border-radius:8px;padding:11px 16px;font-weight:600;cursor:pointer;text-decoration:none;text-align:center}
                  .err{background:#3b0d1f;border:1px solid #9f1239;color:#fecdd3;padding:8px 12px;border-radius:8px}
                  .small{color:#a1a1c4;font-size:13px} .big{font-size:18px}
                </style>
                <main><h1>%s</h1><div class=tag>Spotify Jukebox &middot; Minecraft</div>%s</main></html>
                """.formatted(esc(title), body);
    }

    private static void send(HttpExchange ex, int status, String html) throws IOException {
        byte[] b = html.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
        ex.getResponseHeaders().add("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(b); }
    }

    private static void stopLater(HttpServer server) {
        new Thread(() -> {
            try { Thread.sleep(1000); } catch (InterruptedException ignored) { }
            server.stop(0);
            synchronized (AuthServer.class) { if (running == server) running = null; }
        }, "spotify-jukebox-login-stop").start();
    }

    static Map<String, String> parseQuery(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            if (i > 0) m.put(URLDecoder.decode(part.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
