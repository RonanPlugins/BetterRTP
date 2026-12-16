package me.SuperRonanCraft.BetterRTP.references.file;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.*;

public class EstonianLanguageTest {
    @Test public void bundledEstonianMatchesEnglishKeysAndPlaceholders() throws Exception {
        YamlConfiguration english = load("en.yml");
        YamlConfiguration estonian = load("et.yml");
        assertEquals(english.getKeys(true), estonian.getKeys(true));
        for (String key : english.getKeys(true)) {
            if (!english.isString(key)) continue;
            assertTrue("Expected translated string at " + key, estonian.isString(key));
            String translated = estonian.getString(key);
            assertNotNull(translated);
            assertFalse("Empty translation at " + key, translated.trim().isEmpty());
            assertEquals("Placeholder mismatch at " + key,
                    placeholders(english.getString(key)), placeholders(translated));
        }
        assertTrue("UTF-8 Estonian text must survive loading",
                estonian.getString("Messages.Reload").contains("\u00f5nnestus"));
    }

    private static YamlConfiguration load(String name) throws Exception {
        InputStream resource = EstonianLanguageTest.class.getResourceAsStream("/lang/" + name);
        assertNotNull("Missing bundled language " + name, resource);
        try (InputStreamReader reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
            YamlConfiguration config = new YamlConfiguration();
            config.load(reader);
            return config;
        }
    }

    private static List<String> placeholders(String message) {
        Matcher matcher = Pattern.compile("%[A-Za-z][A-Za-z0-9_]*%").matcher(message);
        List<String> values = new ArrayList<>();
        while (matcher.find()) values.add(matcher.group());
        Collections.sort(values);
        return values;
    }
}
