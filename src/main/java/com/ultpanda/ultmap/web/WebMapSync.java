package com.ultpanda.ultmap.web;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.ultpanda.ultmap.MapState;
import com.ultpanda.ultmap.Settings;
import com.ultpanda.ultmap.UltMap;
import com.ultpanda.ultmap.data.Waypoint;
import com.ultpanda.ultmap.data.WorldKeys;
import com.ultpanda.ultmap.zone.SafeZone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPOutputStream;

/**
 * Sends your exploration, your web-map waypoints/zones and (only if you opt in) your live
 * position to the friends' web map server. Runs only while you're on the server you bound it to.
 * Network calls run in the background; results come back to the game thread on the next tick.
 */
public final class WebMapSync {
    private static final long UPLOAD_EVERY_MS = 15_000;
    private static final long POSITION_EVERY_MS = 1_000;
    private static final long MARKERS_DELAY_MS = 3_000;
    private static final long BACKOFF_MS = 60_000;
    private static final int CHUNKS_PER_UPLOAD = 512;
    private static final Gson GSON = new Gson();

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER) // the token must never be sent somewhere else
            .build();

    private static long lastUpload, lastPosition, pauseUntil;
    private static boolean uploading, positionInFlight, sharingPosition;
    private static int markersVersion = -1;
    private static long markersChangedAt;
    private static String status = "Not set up";
    private static boolean active;

    private WebMapSync() {}

    public static String status() {
        return status;
    }

    public static boolean active() {
        return active;
    }

    /** True when settings are complete and we are on the bound server. */
    private static boolean shouldRun(Settings s) {
        if (!s.webMapEnabled || s.webMapToken.isBlank() || baseUrl(s) == null || s.webMapServer.isBlank()) return false;
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.player != null && s.webMapServer.equals(WorldKeys.current());
    }

    /** https:// only (http:// allowed for localhost testing). Returns null if unusable. */
    static String baseUrl(Settings s) {
        String url = s.webMapUrl == null ? "" : s.webMapUrl.trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        boolean local = url.startsWith("http://localhost") || url.startsWith("http://127.0.0.1");
        if (!url.startsWith("https://") && !local) return null;
        try {
            URI.create(url);
        } catch (IllegalArgumentException e) {
            return null;
        }
        return url;
    }

    /** Once per client tick. */
    public static void tick() {
        Settings s = Settings.get();
        boolean run = shouldRun(s);
        if (run != active) {
            active = run;
            MapState.CACHE.setTrackUploads(run && s.webMapUploadExploration);
            status = run ? "Connected, waiting to send" : idleReason(s);
        }
        // Stop sharing only once no position update is still on its way, so a late update can't undo the stop.
        if (sharingPosition && !positionInFlight && !(run && s.webMapSharePosition)) stopSharingPosition(s);
        if (!run) return;
        MapState.CACHE.setTrackUploads(s.webMapUploadExploration);

        long now = System.currentTimeMillis();
        if (now < pauseUntil) return;

        if (s.webMapUploadExploration && !uploading && now - lastUpload > UPLOAD_EVERY_MS && MapState.CACHE.pendingUploads() > 0) {
            lastUpload = now;
            uploadChunks(s);
        }

        if (s.webMapSharePosition && !positionInFlight && now - lastPosition > POSITION_EVERY_MS) {
            lastPosition = now;
            sendPosition(s);
        }

        if (MapState.version != markersVersion) {
            if (markersChangedAt == 0) markersChangedAt = now;
            if (now - markersChangedAt > MARKERS_DELAY_MS) { // wait for edits to settle
                markersVersion = MapState.version;
                markersChangedAt = 0;
                sendMarkers(s);
            }
        }
    }

    private static String idleReason(Settings s) {
        if (!s.webMapEnabled) return "Off";
        if (s.webMapToken.isBlank()) return "Paste your upload token";
        if (baseUrl(s) == null) return "The map address must start with https://";
        if (s.webMapServer.isBlank()) return "Press \"Use this server\" while on your friends' server";
        return "Paused: only sends while you're on " + s.webMapServer;
    }

    // ------------------------------------------------------------------ requests

    private static HttpRequest.Builder request(Settings s, String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl(s) + path))
                .timeout(Duration.ofSeconds(20))
                .header("Authorization", "Bearer " + s.webMapToken.trim())
                .header("User-Agent", "UltMap/" + UltMap.MODID);
    }

    private static void uploadChunks(Settings s) {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        List<Long> keys;
        try (DataOutputStream out = new DataOutputStream(raw)) {
            keys = MapState.CACHE.writeUpload(out, MapState.dimension, CHUNKS_PER_UPLOAD);
        } catch (IOException e) {
            return;
        }
        if (keys.isEmpty()) return;
        byte[] data = raw.toByteArray();
        uploading = true;
        HttpRequest.Builder builder = request(s, "/api/upload").header("Content-Type", "application/octet-stream");
        CompletableFuture.supplyAsync(() -> gzip(data))
                .thenCompose(gz -> HTTP.sendAsync(builder.POST(HttpRequest.BodyPublishers.ofByteArray(gz)).build(),
                        HttpResponse.BodyHandlers.ofString()))
                .whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
                    uploading = false;
                    if (err == null && res.statusCode() == 200) {
                        status = "Sent " + keys.size() + " chunks (" + MapState.CACHE.pendingUploads() + " waiting)";
                    } else {
                        MapState.CACHE.requeue(keys);
                        failed(res == null ? null : res.statusCode(), err);
                    }
                }));
    }

    private static byte[] gzip(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length / 4);
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(data);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out.toByteArray();
    }

    private static void sendPosition(Settings s) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        JsonObject body = new JsonObject();
        body.addProperty("d", MapState.dimension);
        body.addProperty("x", Math.round(p.getX() * 10) / 10.0);
        body.addProperty("y", Math.round(p.getY() * 10) / 10.0);
        body.addProperty("z", Math.round(p.getZ() * 10) / 10.0);
        body.addProperty("yaw", Math.round(p.getYRot()));
        positionInFlight = true;
        sharingPosition = true;
        postJson(s, "/api/position", body.toString(), ok -> positionInFlight = false);
    }

    private static void stopSharingPosition(Settings s) {
        sharingPosition = false;
        if (baseUrl(s) == null || s.webMapToken.isBlank()) return;
        postJson(s, "/api/position", "{\"share\":false}", ok -> {});
    }

    /** Waypoints and zones you marked "On web map" in this world (all dimensions). */
    private static void sendMarkers(Settings s) {
        List<Map<String, Object>> waypoints = new ArrayList<>();
        for (Waypoint w : MapState.WAYPOINTS.all()) {
            if (!w.web) continue;
            Map<String, Object> m = new HashMap<>();
            m.put("n", w.name);
            m.put("d", w.dimension);
            m.put("x", w.x);
            m.put("y", w.y);
            m.put("z", w.z);
            m.put("c", w.color);
            waypoints.add(m);
        }
        List<Map<String, Object>> zones = new ArrayList<>();
        for (SafeZone z : MapState.ZONES.all()) {
            if (!z.web) continue;
            Map<String, Object> m = new HashMap<>();
            m.put("n", z.name);
            m.put("d", z.dimension);
            m.put("c", z.color);
            List<int[]> pts = new ArrayList<>();
            for (SafeZone.Point p : z.points) pts.add(new int[]{p.x, p.z});
            m.put("p", pts);
            zones.add(m);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("waypoints", waypoints);
        body.put("zones", zones);
        postJson(s, "/api/markers", GSON.toJson(body), ok -> {
            if (ok) status = "Shared " + waypoints.size() + " waypoints and " + zones.size() + " zones";
        });
    }

    private static void postJson(Settings s, String path, String json, java.util.function.Consumer<Boolean> done) {
        HttpRequest req = request(s, path).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
        HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString())
                .whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
                    boolean ok = err == null && res.statusCode() == 200;
                    if (!ok) failed(res == null ? null : res.statusCode(), err);
                    done.accept(ok);
                }));
    }

    private static void failed(Integer code, Throwable err) {
        if (code != null && code == 401) {
            status = "The server didn't accept your token. Ask for a new one.";
            pauseUntil = System.currentTimeMillis() + BACKOFF_MS * 5;
        } else if (code != null && code == 429) {
            status = "Sending too often, slowing down";
            pauseUntil = System.currentTimeMillis() + BACKOFF_MS;
        } else {
            status = code != null ? "Server error " + code + ", retrying in a minute" : "Can't reach the web map, retrying in a minute";
            pauseUntil = System.currentTimeMillis() + BACKOFF_MS;
            if (err != null) UltMap.LOGGER.debug("Web map request failed", err);
        }
    }

    /** "Test connection" button: asks the server who this token belongs to. */
    public static void test(java.util.function.Consumer<String> result) {
        Settings s = Settings.get();
        if (baseUrl(s) == null) {
            result.accept("The map address must start with https://");
            return;
        }
        if (s.webMapToken.isBlank()) {
            result.accept("Paste your upload token first.");
            return;
        }
        HTTP.sendAsync(request(s, "/api/ping").GET().build(), HttpResponse.BodyHandlers.ofString())
                .whenComplete((res, err) -> Minecraft.getInstance().execute(() -> {
                    if (err != null) {
                        result.accept("Can't reach " + baseUrl(s));
                    } else if (res.statusCode() == 200) {
                        try {
                            JsonObject o = GSON.fromJson(res.body(), JsonObject.class);
                            result.accept("Connected as " + o.get("name").getAsString() + " to \"" + o.get("world").getAsString() + "\"");
                        } catch (RuntimeException e) {
                            result.accept("Connected, but the reply looked wrong");
                        }
                    } else if (res.statusCode() == 401) {
                        result.accept("The server didn't accept that token.");
                    } else {
                        result.accept("Server answered " + res.statusCode());
                    }
                }));
        pauseUntil = 0;
    }

    /** Forget the "already sent" state so everything is sent again (e.g. after changing the token). */
    public static void reset() {
        markersVersion = -1;
        pauseUntil = 0;
        active = false;
    }
}
