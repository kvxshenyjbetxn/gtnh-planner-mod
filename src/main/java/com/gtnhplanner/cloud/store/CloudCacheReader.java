package com.gtnhplanner.cloud.store;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtnhplanner.GtnhPlanner;

/**
 * Reads one account's cached cloud plans, left on this device by older versions under
 * {@code <game dir>/gtnhplanner/cloud/<accountId>/}: per doc the last confirmed plan with its seq
 * ({@code docs/<key>/plan.json}), the batches never acknowledged ({@code pending.json}) and the pins
 * ({@code pins.json}), and the device's tabs ({@code device.json}). Read only: nothing here writes or deletes.
 */
public final class CloudCacheReader {

    /** The last plan the service confirmed, and the seq it was at. */
    public record Doc(String key, long seq, JsonObject plan) {}

    /** One local edit that was never acknowledged: its id and its ops. */
    public record Batch(String cid, JsonArray ops) {}

    private final File dir;

    public CloudCacheReader(final File dir) {
        this.dir = dir;
    }

    /** The account folders under {@code <game dir>/gtnhplanner/cloud}, in name order; none when there is no cache. */
    public static List<File> accounts(final File mcDataDir) {
        final File[] subs = new File(mcDataDir, "gtnhplanner/cloud").listFiles(File::isDirectory);
        if (subs == null) return List.of();
        Arrays.sort(subs, java.util.Comparator.comparing(File::getName));
        return List.of(subs);
    }

    /** Every doc this account has a confirmed plan for; one that does not read is warned about and left out. */
    public List<Doc> docs() {
        final List<Doc> out = new ArrayList<>();
        final File[] subs = new File(dir, "docs").listFiles(File::isDirectory);
        if (subs == null) return out;
        Arrays.sort(subs, java.util.Comparator.comparing(File::getName));
        for (final File d : subs) {
            final JsonObject o = readJson(new File(d, "plan.json"));
            if (o == null) continue;
            try {
                if (!(o.get("plan") instanceof JsonObject)) continue;
                out.add(
                    new Doc(
                        o.get("key")
                            .getAsString(),
                        o.get("seq")
                            .getAsLong(),
                        o.getAsJsonObject("plan")));
            } catch (final RuntimeException e) {
                GtnhPlanner.LOG.warn("Skipping a malformed cached plan in {}", d, e);
            }
        }
        return out;
    }

    /** The batches of a doc never acknowledged, oldest first. */
    public List<Batch> pending(final String key) {
        final List<Batch> out = new ArrayList<>();
        try {
            final JsonObject o = readJson(new File(docDir(key), "pending.json"));
            if (o != null && o.get("batches") instanceof JsonArray)
                for (final JsonElement e : o.getAsJsonArray("batches")) {
                    final JsonObject b = e.getAsJsonObject();
                    out.add(
                        new Batch(
                            b.get("cid")
                                .getAsString(),
                            b.getAsJsonArray("ops")));
                }
        } catch (final RuntimeException e) {
            GtnhPlanner.LOG.warn("Skipping malformed pending batches for {}", key, e);
        }
        return out;
    }

    /** The pinned card ids of a doc. */
    public List<String> pins(final String key) {
        final List<String> out = new ArrayList<>();
        try {
            final JsonObject o = readJson(new File(docDir(key), "pins.json"));
            if (o != null && o.get("ids") instanceof JsonArray)
                for (final JsonElement e : o.getAsJsonArray("ids")) out.add(e.getAsString());
        } catch (final RuntimeException e) {
            GtnhPlanner.LOG.warn("Skipping malformed pins for {}", key, e);
        }
        return out;
    }

    /** The device's tabs ({@code order}, {@code open}, {@code lastOpen}, {@code active}); empty when there are none. */
    public JsonObject device() {
        final JsonObject o = readJson(new File(dir, "device.json"));
        return o == null ? new JsonObject() : o;
    }

    private File docDir(final String key) {
        return new File(new File(dir, "docs"), safe(key));
    }

    /** A key as the folder name it was kept under: doc keys carry a colon, which Windows does not allow. */
    private static String safe(final String key) {
        return key.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /** A file's JSON, or null when it is missing or unreadable. */
    @Nullable
    private static JsonObject readJson(final File f) {
        if (!f.isFile()) return null;
        try {
            return new JsonParser().parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8))
                .getAsJsonObject();
        } catch (final IOException | RuntimeException e) {
            GtnhPlanner.LOG.warn("Could not read {}", f, e);
            return null;
        }
    }
}
