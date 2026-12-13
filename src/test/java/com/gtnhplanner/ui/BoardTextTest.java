package com.gtnhplanner.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.gtnhplanner.data.flowchart.balancer.SolverMessage;

class BoardTextTest {

    private static final String BASE = "gtnhplanner.board.";
    private static final Pattern CALL = Pattern.compile("\\btr\\(\\s*\"([^\"]+)\"\\s*([,)])");
    private static final Pattern FORMAT = Pattern.compile("%(?:(\\d+)\\$)?([a-zA-Z])");

    private static Properties load(String file) throws IOException {
        Properties catalog = new Properties();
        try (var stream = BoardTextTest.class.getResourceAsStream(file)) {
            assertNotNull(stream, file);
            catalog.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return catalog;
    }

    private static List<String> arguments(String text) {
        final var found = FORMAT.matcher(text);
        final List<String> args = new ArrayList<>();
        int next = 1;
        while (found.find()) {
            String index = found.group(1) == null ? Integer.toString(next++) : found.group(1);
            args.add(index + found.group(2));
        }
        return args.stream()
            .sorted()
            .toList();
    }

    @Test
    void allBoardCallsAndSolverMessagesHaveEnglishText() throws IOException {
        Properties en = load("/assets/gtnhplanner/lang/en_US.lang");
        for (SolverMessage reason : SolverMessage.values()) assertTrue(en.containsKey(reason.key()), reason.key());
        int checked = 0;
        try (var files = Files.walk(Path.of("src/main/java/com/gtnhplanner"))) {
            for (var file : files.filter(
                p -> p.toString()
                    .endsWith(".java"))
                .toList()) {
                var calls = CALL.matcher(Files.readString(file));
                while (calls.find()) {
                    String key = BASE + calls.group(1);
                    String text = en.getProperty(key);
                    assertNotNull(text, key);
                    assertFalse(text.isBlank(), key);
                    assertEquals(
                        calls.group(2)
                            .equals(")"),
                        arguments(text).isEmpty(),
                        key);
                    checked++;
                }
            }
        }
        assertTrue(checked > 200);
        assertEquals("IV glass or better", BoardText.tr("glass.minimum", "IV"));
    }

    private static List<String> problems(Properties en, Properties locale) {
        return en.stringPropertyNames()
            .stream()
            .filter(k -> k.startsWith(BASE) || k.startsWith("gtnhplanner.solver."))
            .filter(
                k -> locale.getProperty(k, "")
                    .isBlank() || !arguments(en.getProperty(k)).equals(arguments(locale.getProperty(k))))
            .sorted()
            .toList();
    }

    @Test
    void longLocaleCanReorderArgumentsButCannotDropKeysOrChangeTypes() throws IOException {
        Properties en = load("/assets/gtnhplanner/lang/en_US.lang");
        Properties longer = new Properties();
        longer.putAll(en);
        Properties overrides = load("/board-long.lang");
        assertTrue(
            en.keySet()
                .containsAll(overrides.keySet()));
        longer.putAll(overrides);
        assertEquals(List.of(), problems(en, longer));
        String plans = longer.getProperty(BASE + "bar.plans"), share = longer.getProperty(BASE + "bar.share");
        int roomy = (plans.length() + share.length()) * 6 + 24 + 48;
        assertEquals(TopBarFit.PICTURES, TopBarFit.step(330 - 8, new int[] { roomy, 90, 82 }, TopBarFit.ROOM_ONE));
        longer.remove(BASE + "bar.share_tip");
        longer.setProperty(BASE + "share.sent", "Shared %d");
        longer.setProperty(BASE + "solve.shortfall", "Only %s of %s");
        assertEquals(
            List.of(BASE + "bar.share_tip", BASE + "share.sent", BASE + "solve.shortfall"),
            problems(en, longer));
    }
}
