package com.qkdream.firecontrolcompat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The on/off switch of the terrain radar screen, and the place that keeps it written down.
 *
 * <p>The screen has been on since it was added, which was fine while the only complaint about it
 * was that it did nothing. Once it started doing something the complaint became the opposite one:
 * a crew that wants to see everything a radar paints - or that suspects the screen of hiding a
 * target it should have - had no way to turn it off without editing the jar. It is now a command
 * (<code>/firecontrol occlusion off</code>) and a config line, and both live here.</p>
 *
 * <p>The precedence is deliberately the simple one: the file is read once at class initialisation
 * and the command overrides it for the rest of the session, writing the new value back to the file
 * so the next start comes up the same way. A switch whose state cannot be written down is worse
 * than none, because the crew re-types it every session and cannot tell whether the game respects
 * it.</p>
 *
 * <h2>Default is off (1.80)</h2>
 *
 * <p>It used to be on, on the argument that an install with no config line should behave like every
 * build before the switch existed. The field reports ended that argument: the terrain screen was
 * the most expensive thing a radar did (a 3200-block ray measured at 0.55 s, max 8.09 s, in the
 * 1.80 TPS report), and a screen nobody asked for must not be the reason a server stutters. So a
 * fresh install now behaves like {@code occlusionEnabled=off}. Turning it on is one command, and
 * what it then runs is the upstream engine (see {@link RadarTerrain}), not our own rays.</p>
 *
 * <p>Written key:</p>
 *
 * <pre>occlusionEnabled=on|off</pre>
 *
 * <p>The line this switch prints, on start-up and on every change:</p>
 *
 * <pre>occlusion: default=off source=&lt;config|command&gt; enabled=&lt;bool&gt;</pre>
 */
public final class OcclusionSwitch {

    /** The same per-mod config file every other switch in this mod reads. */
    private static final String FILE = "config/firecontrolcompat-pod.txt";

    /** The key this switch owns. */
    private static final String KEY = "occlusionEnabled";

    /** {@link #KEY} lower-cased and space-free, as every reader in this mod matches lines. */
    private static final String LOWER_KEY = "occlusionenabled";

    /** Whether the screen may run; off unless the config or the command says on. */
    private static volatile boolean enabled = readConfig();

    /** Whether the command (rather than the file) decided the current value. */
    private static volatile boolean fromCommand;

    private OcclusionSwitch() {
    }

    /** Whether a sweep may cast rays at all. When false every contact reads as visible. */
    public static boolean enabled() {
        return enabled;
    }

    /** {@code config} or {@code command}: what decided the value in use. */
    public static String source() {
        return fromCommand ? "command" : "config";
    }

    /**
     * Turns the screen on or off, writes the value to the config, and says so once.
     *
     * @return the value now in use
     */
    public static boolean set(boolean want) {
        enabled = want;
        fromCommand = true;
        // A different answer means every remembered verdict was decided under the old one.
        OcclusionCache.invalidate();
        RadarTerrain.forget();
        try {
            persist(want);
        } catch (RuntimeException ignored) {
            // persist() already logs its own failure; the session state still stands.
        }
        FireControlCompat.LOGGER.info(
                "occlusion: default=off source=command enabled={}", enabled);
        return enabled;
    }

    /**
     * Prints which engine the enabled screen would use, once at start-up.
     *
     * <p>Needed because the switch is <b>off</b> by default: with nothing enabled, a sweep never
     * runs, so the engine line in {@link RadarTerrain} would never appear - and a bug report then
     * cannot tell "upstream is not installed, the ray fallback is in use" from "the switch is off,
     * nothing ran at all".</p>
     */
    public static void reportEngine() {
        FireControlCompat.LOGGER.info(
                "occlusion: engine={} enabled={} source={} default=off",
                RadarTerrain.engineName(), enabled, source());
    }

    /**
     * Reads {@code occlusionEnabled} from the config; <b>off</b> when the line is absent or
     * unreadable.
     *
     * <p>Announces its answer once, because a screen that silently turns itself off is
     * indistinguishable from a screen that is broken - the same lesson the seat-view-port gate
     * taught. Off is the default for a new install (see the class comment), and an unreadable file
     * is treated as "off" as well: the safe direction for an expensive filter is "do not run it",
     * and the line says which of the two happened.</p>
     */
    private static boolean readConfig() {
        boolean value = false;
        try {
            Path path = Path.of(FILE);
            if (Files.isRegularFile(path)) {
                for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
                    String text = line.trim().toLowerCase().replace(" ", "");
                    if (!text.startsWith(LOWER_KEY)) {
                        continue;
                    }
                    int equals = text.indexOf('=');
                    String raw = equals < 0 ? "off" : text.substring(equals + 1).trim();
                    boolean off = raw.startsWith("off") || raw.startsWith("false") || raw.startsWith("0");
                    value = !off;
                    break;
                }
            }
        } catch (IOException | RuntimeException failure) {
            FireControlCompat.LOGGER.info(
                    "occlusion: config unreadable, leaving the screen off: {}", failure.toString());
            value = false;
        }
        FireControlCompat.LOGGER.info(
                "occlusion: default=off source=config enabled={}", value);
        return value;
    }

    /**
     * Writes {@code occlusionEnabled=on|off} into the config, leaving every other line alone.
     *
     * <p>The file is shared with the pod and blueprint switches, so it is rewritten line by line
     * rather than replaced: an existing line of this key is updated in place, and the key is
     * appended only when it is not there yet.</p>
     */
    private static void persist(boolean want) {
        String value = KEY + "=" + (want ? "on" : "off");
        try {
            Path path = Path.of(FILE);
            List<String> lines = Files.isRegularFile(path)
                    ? new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8))
                    : new ArrayList<>();
            boolean replaced = false;
            for (int i = 0; i < lines.size(); i++) {
                String text = lines.get(i).trim().toLowerCase().replace(" ", "");
                if (!text.startsWith(LOWER_KEY)) {
                    continue;
                }
                lines.set(i, value);
                replaced = true;
            }
            if (!replaced) {
                lines.add(value);
            }
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(path, lines, StandardCharsets.UTF_8);
            FireControlCompat.LOGGER.info("occlusion: {} written to {}", value, FILE);
        } catch (IOException | RuntimeException failure) {
            FireControlCompat.LOGGER.warn(
                    "occlusion: could not write {} to {}: {}", value, FILE, failure.toString());
        }
    }
}
