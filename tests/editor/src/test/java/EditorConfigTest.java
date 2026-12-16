import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public class EditorConfigTest {
    private final String original = "Language-File: en.yml\nSettings:\n  MaxAttempts: 32\n  PreloadRadius: 5\nDefault:\n  MinRadius: 10\n  MaxRadius: 1000\n  Shape: square\n  Biomes: []\n";
    private void rejected(String edited) throws Exception {
        try { SchemaConfig.validate(original, edited); fail("Expected rejection"); }
        catch (java.io.IOException expected) { }
    }
    private String addons() throws Exception {
        return new String(Files.readAllBytes(Paths.get("../../BetterRTPAddons/src/main/resources/config.yml")), StandardCharsets.UTF_8);
    }
    @Test public void acceptsAddonDefaultsAndCollectionEdits() throws Exception {
        String before = addons();
        SchemaConfig.validate(before, before);
        String after = before.replace("600: ", "300: ").replace("world_nether:", "survival:").replace("Lines: 3", "Lines: 4");
        SchemaConfig.validate(before, after);
        Path dir = Files.createTempDirectory("addons-editor");
        Path file = dir.resolve("config.yml");
        Files.write(file, before.getBytes(StandardCharsets.UTF_8));
        Path backup = SchemaConfig.apply(file, before.getBytes(StandardCharsets.UTF_8), after, () -> {});
        assertEquals(before, new String(Files.readAllBytes(backup), StandardCharsets.UTF_8));
        assertTrue(SchemaConfig.equivalent(after, new String(Files.readAllBytes(file), StandardCharsets.UTF_8)));
    }
    @Test public void rejectsInvalidAddonSettingsAndUnsafeYaml() throws Exception {
        String before = addons();
        for (String after : new String[] {
                before.replace("Lines: 3", "Lines: wrong"), before + "Bad: &anchor value\n",
                before + "Bad: !!java/object something\n", before + "Bad:\n  ==: org.bukkit.inventory.ItemStack\n" }) {
            try { SchemaConfig.validate(before, after); fail("Expected addon validation failure"); }
            catch (java.io.IOException expected) { }
        }
    }
    @Test public void acceptsValidChange() throws Exception { SchemaConfig.validate(original, original.replace("1000", "2000")); }
    @Test public void acceptsEstonianLanguageThroughEditorSync() throws Exception {
        String edited = original.replace("Language-File: en.yml", "Language-File: et.yml");
        SchemaConfig.validate(original, edited);
        Path dir = Files.createTempDirectory("betterrtp-editor-estonian");
        Path file = dir.resolve("config.yml");
        try {
            Files.write(file, original.getBytes(StandardCharsets.UTF_8));
            Path backup = SchemaConfig.apply(file, original.getBytes(StandardCharsets.UTF_8), edited, () -> {});
            assertEquals(original, new String(Files.readAllBytes(backup), StandardCharsets.UTF_8));
            assertTrue(SchemaConfig.equivalent(edited, new String(Files.readAllBytes(file), StandardCharsets.UTF_8)));
            assertTrue(new String(Files.readAllBytes(file), StandardCharsets.UTF_8).contains("et.yml"));
        } finally {
            try (java.util.stream.Stream<Path> files = Files.walk(dir)) {
                files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.delete(p); } catch (java.io.IOException e) { throw new RuntimeException(e); }
                });
            }
        }
    }
    @Test public void rejectsWrongTypeAndRange() throws Exception {
        rejected(original.replace("1000", "false"));
        SchemaConfig.validate(original, original.replace("1000", "5"));
        SchemaConfig.validate(original, original + "Injected: true\n");
    }
    @Test public void rejectsAliasesAndTags() throws Exception {
        rejected(original + "Alias: &x value\n");
        rejected(original + "Tag: !!java/object foo\n");
        rejected(original + "Object:\n  ==: org.bukkit.inventory.ItemStack\n");
    }
    @Test public void validatesBundledConfig() throws Exception {
        String bundled = new String(Files.readAllBytes(Paths.get("../../BetterRTP-Core/src/main/resources/config.yml")), StandardCharsets.UTF_8);
        SchemaConfig.validate(bundled, bundled.replace("MaxRadius: 1000\n", "MaxRadius: 2000\n"));
    }
    @Test public void allowsStaleWritesAndKeepsNewFileAfterReloadFailure() throws Exception {
        Path dir = Files.createTempDirectory("betterrtp-editor-apply"); Path file = dir.resolve("config.yml");
        byte[] snapshot = original.getBytes(StandardCharsets.UTF_8);
        try {
            Files.write(file, snapshot);
            String edited = original.replace("1000", "2000");
            Path backup = SchemaConfig.apply(file, snapshot, edited, () -> {});
            assertArrayEquals(snapshot, Files.readAllBytes(backup));
            assertTrue(SchemaConfig.equivalent(edited, new String(Files.readAllBytes(file), StandardCharsets.UTF_8)));
            // The original snapshot is now stale; applying it is intentionally allowed.
            SchemaConfig.apply(file, snapshot, original, () -> {});
            assertArrayEquals(snapshot, Files.readAllBytes(file));
            byte[] current = Files.readAllBytes(file);
            final int[] reloads = { 0 };
            try {
                SchemaConfig.apply(file, current, edited, () -> { reloads[0]++; throw new java.io.IOException("Simulated reload failure"); });
                fail("Reload should fail");
            } catch (java.io.IOException expected) { }
            assertEquals(1, reloads[0]);
            assertArrayEquals(edited.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(file));
            byte[] unchanged = Files.readAllBytes(file);
            try { SchemaConfig.apply(file, snapshot, "broken: [", () -> fail("Must not reload")); fail("Must reject invalid config"); }
            catch (Exception expected) { }
            assertArrayEquals(unchanged, Files.readAllBytes(file));
        } finally {
            try (java.util.stream.Stream<Path> files = Files.walk(dir)) {
                files.sorted(java.util.Comparator.reverseOrder()).forEach(p -> { try { Files.delete(p); } catch (java.io.IOException e) { throw new RuntimeException(e); } });
            }
        }
    }
    @Test public void validatesCollectionFixtures() throws Exception {
        Path root = Paths.get("src/test/resources/collections");
        String baseline = new String(Files.readAllBytes(root.resolve("baseline.yml")), StandardCharsets.UTF_8);
        try (java.util.stream.Stream<Path> files = Files.list(root)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                String value = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                if (java.util.Arrays.asList("invalid-world-setting.yml", "invalid-biome.yml", "invalid-group-shape.yml", "invalid-target.yml").contains(file.getFileName().toString())) {
                    try { SchemaConfig.validate(baseline, value); fail("Expected rejection: " + file); }
                    catch (java.io.IOException expected) { }
                } else SchemaConfig.validate(baseline, value);
            }
        }
    }

    @Test public void replacesAtomicallyAndBoundsReads() throws Exception {
        Path dir = Files.createTempDirectory("betterrtp-editor-test"); Path file = dir.resolve("config.yml");
        try {
            Files.write(file, original.getBytes(StandardCharsets.UTF_8));
            byte[] replacement = original.replace("1000", "2000").getBytes(StandardCharsets.UTF_8);
            SchemaConfig.replace(file, replacement); assertArrayEquals(replacement, SchemaConfig.read(file));
            Files.write(file, new byte[SchemaConfig.MAX_BYTES + 1]);
            try { SchemaConfig.read(file); fail("Oversized read"); } catch (java.io.IOException expected) { }
        } finally { Files.deleteIfExists(file); Files.deleteIfExists(dir); }
    }
}
