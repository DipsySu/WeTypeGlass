package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Verifies that the checked-in gallery files are portable local theme exports. */
public final class GalleryTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static ThemeFile.Theme read(Path file) throws IOException {
        return ThemeFile.decode(new ByteArrayInputStream(Files.readAllBytes(file)));
    }

    private static void checkCurated(Path gallery) throws Exception {
        List<CuratedThemes.Theme> curated = CuratedThemes.ALL;
        Path themes = gallery.resolve("themes");
        String index = Files.readString(gallery.resolve("README.md"));
        check(Files.isDirectory(themes), "missing curated themes directory");
        for (CuratedThemes.Theme expected : curated) {
            Path file = themes.resolve(expected.id() + ".wtg");
            check(Files.isRegularFile(file), "missing " + file);
            String preview = "images/" + expected.id() + ".jpg";
            check(index.contains(preview) && index.contains("themes/" + file.getFileName()),
                    "missing gallery links for " + expected.id());
            var poster = javax.imageio.ImageIO.read(gallery.resolve(preview).toFile());
            check(poster != null && poster.getWidth() * 5 == poster.getHeight() * 3,
                    "missing or invalid paired poster for " + expected.id());
            ThemeFile.Theme decoded = read(file);
            check(expected.name().equals(decoded.name()), "name mismatch " + expected.id());
            check(expected.settings().equals(decoded.settings()), "settings mismatch " + expected.id());
            check(java.util.Arrays.equals(ThemeFile.encode(expected.name(), expected.settings()),
                    Files.readAllBytes(file)), "noncanonical bytes " + expected.id());
        }
        try (Stream<Path> files = Files.list(themes)) {
            check(files.filter(path -> path.getFileName().toString().endsWith(".wtg")).count() == curated.size(),
                    "unexpected curated theme count");
        }
    }

    private static void checkCommunity(Path gallery) throws Exception {
        Path community = gallery.resolve("community");
        if (!Files.isDirectory(community)) return;
        try (Stream<Path> files = Files.walk(community)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".wtg")).toList()) {
                ThemeFile.Theme decoded = read(file);
                check(!decoded.name().isEmpty(), "empty community name " + file);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Path gallery = args.length == 0 ? Path.of("gallery") : Path.of(args[0]);
        check(Files.isRegularFile(gallery.resolve("README.md")), "missing gallery README");
        checkCurated(gallery);
        checkCommunity(gallery);
        System.out.println("Passed: gallery exports match the curated catalogue and community files decode");
    }
}
