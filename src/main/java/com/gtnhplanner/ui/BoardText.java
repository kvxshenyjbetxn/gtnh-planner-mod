package com.gtnhplanner.ui;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.IllegalFormatException;
import java.util.Locale;
import java.util.Properties;

import net.minecraft.util.StatCollector;

/** Resolve only display text. Recipe identifiers, settings and solve reasons stay language independent. */
public final class BoardText {

    private BoardText() {}

    public static String tr(String key, Object... args) {
        return translate(key, null, args);
    }

    /** Machine models may introduce more controls than the installed language pack knows. */
    public static String setting(String key, String fallback) {
        return translate("setting." + key.replace(':', '.'), fallback);
    }

    private static String translate(String key, String fallback, Object... args) {
        final String id = "gtnhplanner.board." + key;
        String pattern = StatCollector.translateToLocal(id);
        if (pattern.equals(id)) pattern = English.TEXT.getProperty(id, fallback == null ? id : fallback);
        if (args.length == 0) return pattern;
        try {
            return String.format(Locale.ROOT, pattern, args);
        } catch (IllegalFormatException malformedTranslation) {
            return String.format(Locale.ROOT, English.TEXT.getProperty(id, id), args);
        }
    }

    // A headless board has no Minecraft resource reload to install the mod's language file.
    private static final class English {

        static final Properties TEXT = new Properties();
        static {
            try (var input = BoardText.class.getResourceAsStream("/assets/gtnhplanner/lang/en_US.lang")) {
                if (input != null) TEXT.load(new InputStreamReader(input, StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
