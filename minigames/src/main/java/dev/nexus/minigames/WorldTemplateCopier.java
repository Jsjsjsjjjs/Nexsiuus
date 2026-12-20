package dev.nexus.minigames;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/** Safe, first-creation-only world template copier. Never overwrites an existing arena. */
public final class WorldTemplateCopier {
    private WorldTemplateCopier() { }

    public static boolean copyIfMissing(Path worldContainer, String templateName, String destinationName) throws IOException {
        validateName(templateName, "template");
        validateName(destinationName, "destination");
        if (templateName.equalsIgnoreCase(destinationName))
            throw new IllegalArgumentException("template and destination worlds must differ");

        Path root = worldContainer.toAbsolutePath().normalize();
        Path source = root.resolve(templateName).normalize();
        Path destination = root.resolve(destinationName).normalize();
        if (!root.equals(source.getParent()) || !root.equals(destination.getParent()))
            throw new IllegalArgumentException("world paths must be direct children of the world container");
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) return false;
        if (!Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS) ||
                !Files.isRegularFile(source.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("template world is missing or has no level.dat: " + templateName);

        Path staging = Files.createTempDirectory(root, ".nexus-" + destinationName + "-");
        boolean moved = false;
        try {
            try (Stream<Path> paths = Files.walk(source)) {
                for (Path path : paths.toList()) {
                    if (Files.isSymbolicLink(path)) throw new IOException("symbolic links are not allowed in world templates: " + path);
                    Path relative = source.relativize(path);
                    if (relative.toString().isEmpty()) continue;
                    String filename = path.getFileName().toString();
                    if (filename.equals("uid.dat") || filename.equals("session.lock")) continue;
                    Path target = staging.resolve(relative).normalize();
                    if (!target.startsWith(staging)) throw new IOException("template path escaped staging directory");
                    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) Files.createDirectories(target);
                    else if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                        Files.createDirectories(target.getParent());
                        Files.copy(path, target);
                    } else throw new IOException("unsupported filesystem entry in template: " + path);
                }
            }
            if (!Files.isRegularFile(staging.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS))
                throw new IOException("copied template did not contain level.dat");
            // No REPLACE_EXISTING option: a concurrently-created destination is never overwritten.
            Files.move(staging, destination);
            moved = true;
            return true;
        } finally {
            if (!moved && Files.exists(staging, LinkOption.NOFOLLOW_LINKS)) {
                try (Stream<Path> paths = Files.walk(staging)) {
                    for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void validateName(String name, String label) {
        if (name == null || !name.matches("[A-Za-z0-9_-]{1,64}"))
            throw new IllegalArgumentException("invalid " + label + " world name");
    }
}
