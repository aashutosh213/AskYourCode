package com.askyourcode.app.ingestion.validation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Canonical-path containment rules shared by indexing and the source viewer.
 * A path is inside a repository when its real path (all symlinks resolved)
 * starts with the repository's real path. Symlinks that stay inside the
 * repository are followed; symlinks that leave it are treated as absent.
 */
public final class RepositoryPaths {

    private RepositoryPaths() {
    }

    /** Real path of a repository root, or empty when it is missing or not a directory. */
    public static Optional<Path> realRoot(Path root) {
        try {
            Path real = root.toRealPath();
            return Files.isDirectory(real) ? Optional.of(real) : Optional.empty();
        } catch (IOException | SecurityException ex) {
            return Optional.empty();
        }
    }

    /** True when {@code path} exists and its real path is inside {@code realRoot}. */
    public static boolean isContained(Path realRoot, Path path) {
        try {
            return path.toRealPath().startsWith(realRoot);
        } catch (IOException | SecurityException ex) {
            return false;
        }
    }

    /**
     * Resolves a relative path against a real repository root and returns the
     * file's real path when it is a regular file inside the root.
     */
    public static Optional<Path> resolveContainedFile(Path realRoot, String relativePath) {
        Path candidate = realRoot.resolve(relativePath).normalize();
        if (!candidate.startsWith(realRoot)) return Optional.empty();
        try {
            Path real = candidate.toRealPath();
            if (!real.startsWith(realRoot) || !Files.isRegularFile(real)) return Optional.empty();
            return Optional.of(real);
        } catch (IOException | SecurityException ex) {
            return Optional.empty();
        }
    }
}
