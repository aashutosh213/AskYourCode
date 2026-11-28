package com.askyourcode.app.ingestion;

import com.askyourcode.app.ingestion.validation.IndexedRepositoryLookup;
import com.askyourcode.app.ingestion.validation.InvalidRequestException;
import com.askyourcode.app.ingestion.validation.RepositoryPaths;
import com.askyourcode.app.ingestion.validation.RequestValidation;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@RestController
@RequestMapping("/api/source")
public class SourceFileController {

    private static final int CONTEXT_LINES = 20;
    private final IndexedRepositoryLookup repositoryLookup;

    public SourceFileController(IndexedRepositoryLookup repositoryLookup) {
        this.repositoryLookup = repositoryLookup;
    }

    @GetMapping
    public ResponseEntity<?> getSource(
            @RequestParam String repositoryPath,
            @RequestParam String fileRelativePath,
            @RequestParam(defaultValue = "1") int startLine,
            @RequestParam(required = false) Integer endLine) {
        String relativePath = RequestValidation.requireRelativeFilePath("fileRelativePath", fileRelativePath);
        if (startLine < 1) {
            throw InvalidRequestException.badRequest("startLine", "startLine must be 1 or greater.");
        }
        int requestedEnd = endLine == null ? startLine : endLine;
        if (requestedEnd < startLine) {
            throw InvalidRequestException.badRequest("endLine", "endLine must not be before startLine.");
        }
        if (!isSupportedSource(relativePath)) {
            throw InvalidRequestException.badRequest("fileRelativePath", "fileRelativePath is not a supported source file type.");
        }

        var repository = repositoryLookup.require(repositoryPath);
        Path root = Path.of(repository.getPath());
        Path realRoot = RepositoryPaths.realRoot(root).orElseThrow(() ->
                InvalidRequestException.notFound("repositoryPath", "Indexed repository directory no longer exists."));
        Path sourceFile = RepositoryPaths.resolveContainedFile(realRoot, relativePath).orElseThrow(() ->
                InvalidRequestException.notFound("fileRelativePath", "Source file was not found in the indexed repository."));

        try {
            List<String> lines = Files.readAllLines(sourceFile);
            if (startLine > Math.max(1, lines.size())) {
                throw InvalidRequestException.badRequest("startLine",
                        "startLine is past the end of the file (" + lines.size() + " lines).");
            }
            int safeEnd = Math.min(requestedEnd, Math.max(startLine, lines.size()));
            int contextStart = Math.max(1, startLine - CONTEXT_LINES);
            int contextEnd = Math.min(lines.size(), safeEnd + CONTEXT_LINES);
            List<SourceLine> sourceLines = java.util.stream.IntStream.rangeClosed(contextStart, contextEnd)
                    .mapToObj(number -> new SourceLine(number, lines.get(number - 1), number >= startLine && number <= safeEnd))
                    .toList();
            return ResponseEntity.ok(new SourceFileResponse(
                    repository.getPath(), relativePath, startLine, safeEnd, sourceLines));
        } catch (MalformedInputException ex) {
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(new ErrorResponse("Source file is not valid UTF-8 text."));
        } catch (IOException ex) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new ErrorResponse("Unable to read the source file."));
        }
    }

    private boolean isSupportedSource(String relativePath) {
        String name = relativePath.toLowerCase();
        return name.endsWith(".java") || name.endsWith(".js") || name.endsWith(".ts")
                || name.endsWith(".tsx") || name.endsWith(".py");
    }

    public record SourceFileResponse(String repositoryPath, String filePath, int startLine,
                                     int endLine, List<SourceLine> lines) {}

    public record SourceLine(int number, String content, boolean highlighted) {}

    private record ErrorResponse(String error) {}
}
