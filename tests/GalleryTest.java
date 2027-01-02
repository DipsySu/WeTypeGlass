package io.github.wetypeglass;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/** Verifies that the checked-in gallery v1 and v2 files match the curated catalogue and decode cleanly. */
public final class GalleryTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static ThemeFile.Theme read(Path file) throws IOException {
        return ThemeFile.decode(new ByteArrayInputStream(Files.readAllBytes(file)));
    }

    private static void checkCurated(Path gallery) throws Exception {
        List<CuratedThemes.Theme> curated = CuratedThemes.ALL;
        Path v1Dir = gallery.resolve("themes");
        Path v2Dir = v1Dir.resolve("v2");
        String index = Files.readString(gallery.resolve("README.md"));
        check(Files.isDirectory(v1Dir), "missing curated v1 themes directory");
        check(Files.isDirectory(v2Dir), "missing curated v2 themes directory");
        for (CuratedThemes.Theme expected : curated) {
            Path v1File = v1Dir.resolve(expected.id() + ".wtg");
            Path v2File = v2Dir.resolve(expected.id() + ".wtg");
            check(Files.isRegularFile(v1File), "missing v1 " + v1File);
            check(Files.isRegularFile(v2File), "missing v2 " + v2File);
            String preview = "images/" + expected.id() + ".jpg";
            check(index.contains(preview)
                            && index.contains("themes/" + v1File.getFileName())
                            && index.contains("themes/v2/" + v2File.getFileName()),
                    "missing gallery links for " + expected.id());
            var poster = javax.imageio.ImageIO.read(gallery.resolve(preview).toFile());
            check(poster != null && poster.getWidth() * 5 == poster.getHeight() * 3,
                    "missing or invalid paired poster for " + expected.id());

            ThemeFile.Theme decodedV1 = read(v1File);
            check(expected.name().equals(decodedV1.name()), "v1 name mismatch " + expected.id());
            check(expected.settings().equals(decodedV1.settings()), "v1 settings mismatch " + expected.id());
            check(Arrays.equals(ThemeFile.encodeV1(expected.name(), expected.settings()),
                    Files.readAllBytes(v1File)), "noncanonical v1 bytes " + expected.id());

            ThemeFile.Theme decodedV2 = read(v2File);
            check(expected.name().equals(decodedV2.name()), "v2 name mismatch " + expected.id());
            check(expected.settings().equals(decodedV2.settings()), "v2 settings mismatch " + expected.id());
            check(Arrays.equals(ThemeFile.encode(expected.name(), expected.settings()),
                    Files.readAllBytes(v2File)), "noncanonical v2 bytes " + expected.id());
        }
        try (Stream<Path> files = Files.list(v1Dir)) {
            check(files.filter(Files::isRegularFile)
                            .filter(path -> path.getFileName().toString().endsWith(".wtg")).count() == curated.size(),
                    "unexpected curated v1 theme count");
        }
        try (Stream<Path> files = Files.list(v2Dir)) {
            check(files.filter(Files::isRegularFile)
                            .filter(path -> path.getFileName().toString().endsWith(".wtg")).count() == curated.size(),
                    "unexpected curated v2 theme count");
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
        System.out.println("Passed: gallery v1 & v2 exports match the curated catalogue and community files decode");
    }
}
