package com.voqii.slayercup.hooks;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Posts results to a Discord webhook (S1). Async; never touches the server. Mentions are disabled
 * ({@code allowed_mentions.parse = []}) and only names and times are posted. One retry, then a single WARN.
 */
public final class DiscordWebhook {
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Logger log;

    public DiscordWebhook(Logger log) {
        this.log = log;
    }

    /** Escapes Discord markdown so names like Grey_Creyon don't turn into italics. */
    public static String escape(String s) {
        return s == null ? "" : s.replaceAll("([\\\\*_~`|>#\\[\\]()-])", "\\\\$1").replace("@", "@​");
    }

    public static String body(String username, List<String> lines) {
        JsonObject o = new JsonObject();
        o.addProperty("username", username);
        String content = String.join("\n", lines);
        o.addProperty("content", content.length() > 1990 ? content.substring(0, 1990) : content);
        JsonObject am = new JsonObject();
        am.add("parse", new JsonArray());
        o.add("allowed_mentions", am);
        return o.toString();
    }

    public CompletableFuture<Boolean> post(String url, String username, List<String> lines) {
        String json = body(username, lines);
        return send(url, json).thenCompose(ok -> {
            if (ok) return CompletableFuture.completedFuture(true);
            return CompletableFuture.supplyAsync(() -> null, CompletableFuture.delayedExecutor(10, TimeUnit.SECONDS))
                    .thenCompose(x -> send(url, json))
                    .thenApply(ok2 -> {
                        if (!ok2) log.warning("Discord webhook post failed twice; results were not posted to Discord");
                        return ok2;
                    });
        });
    }

    private CompletableFuture<Boolean> send(String url, String json) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "SlayerCup")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build();
            return http.sendAsync(req, HttpResponse.BodyHandlers.discarding())
                    .thenApply(r -> r.statusCode() / 100 == 2)
                    .exceptionally(t -> false);
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(false);
        }
    }
}
