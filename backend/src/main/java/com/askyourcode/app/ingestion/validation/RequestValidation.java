package com.askyourcode.app.ingestion.validation;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * Shared syntactic checks for request parameters. These only look at the
 * request text; filesystem containment is handled by {@link RepositoryPaths}.
 */
public final class RequestValidation {

    public static final int MAX_PATH_LENGTH = 4096;
    public static final int MAX_QUERY_LENGTH = 4000;
    public static final int MAX_SEARCH_LIMIT = 100;
    public static final int DEFAULT_SEARCH_LIMIT = 10;
    public static final int MAX_ASK_LIMIT = 10;
    public static final int DEFAULT_ASK_LIMIT = 5;
    public static final int MAX_PAGE_SIZE = 100;

    private RequestValidation() {
    }

    /**
     * Validates a repository root path and returns it as an absolute,
     * normalized path. Relative paths are rejected because they would resolve
     * against the backend's working directory, not the user's.
     */
    public static Path requireRepositoryPath(String raw) {
        String field = "repositoryPath";
        requireText(field, raw, MAX_PATH_LENGTH, false);
        Path path;
        try {
            path = Path.of(raw);
        } catch (InvalidPathException ex) {
            throw InvalidRequestException.badRequest(field, "repositoryPath is not a valid path.");
        }
        if (!path.isAbsolute()) {
            throw InvalidRequestException.badRequest(field, "repositoryPath must be an absolute path.");
        }
        return path.normalize();
    }

    /**
     * Validates a file path relative to a repository root and returns it with
     * forward slashes. Absolute paths and any ".." segment are rejected, so a
     * request can never name a file outside the repository by its spelling.
     */
    public static String requireRelativeFilePath(String field, String raw) {
        requireText(field, raw, MAX_PATH_LENGTH, false);
        String normalized = raw.replace('\\', '/');
        if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) {
            throw InvalidRequestException.badRequest(field, field + " must be relative to the repository root.");
        }
        for (String segment : normalized.split("/")) {
            if (segment.equals("..")) {
                throw InvalidRequestException.badRequest(field, field + " must not contain '..' segments.");
            }
        }
        Path path;
        try {
            path = Path.of(normalized);
        } catch (InvalidPathException ex) {
            throw InvalidRequestException.badRequest(field, field + " is not a valid path.");
        }
        if (path.isAbsolute()) {
            throw InvalidRequestException.badRequest(field, field + " must be relative to the repository root.");
        }
        return path.normalize().toString().replace('\\', '/');
    }

    public static String requireQuery(String raw) {
        requireText("query", raw, MAX_QUERY_LENGTH, true);
        return raw;
    }

    /** Returns the default when the limit is absent; rejects values outside 1..max. */
    public static int resolveLimit(Integer limit, int defaultValue, int max) {
        if (limit == null) return defaultValue;
        if (limit < 1 || limit > max) {
            throw InvalidRequestException.badRequest("limit", "limit must be between 1 and " + max + ".");
        }
        return limit;
    }

    private static void requireText(String field, String raw, int maxLength, boolean multiline) {
        if (raw == null || raw.isBlank()) {
            throw InvalidRequestException.badRequest(field, field + " is required.");
        }
        if (raw.length() > maxLength) {
            throw InvalidRequestException.badRequest(field, field + " must be at most " + maxLength + " characters.");
        }
        // Queries may contain newlines and tabs (pasted code); paths may not
        // contain any control character. NUL is never allowed.
        boolean invalid = raw.chars().anyMatch(c -> c == 0
                || (Character.isISOControl(c) && !(multiline && (c == '\n' || c == '\r' || c == '\t'))));
        if (invalid) {
            throw InvalidRequestException.badRequest(field, field + " contains control characters.");
        }
    }
}
