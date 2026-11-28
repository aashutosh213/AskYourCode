package com.askyourcode.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.askyourcode.app.ingestion.RepositoryFileMetadata;
import com.askyourcode.app.ingestion.RepositoryIndexingService;
import com.askyourcode.app.ingestion.model.RepositoryEntity;
import com.askyourcode.app.ingestion.repo.RepositoryEntityRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Endpoint coverage for request validation: malformed paths and limits are
 * 400s with a JSON body naming the field, unknown repositories are 404s, and
 * symlinks are treated the same way by indexing and the source viewer.
 */
@SpringBootTest
@AutoConfigureMockMvc
class RequestValidationEndpointTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RepositoryIndexingService indexingService;
    @Autowired private RepositoryEntityRepository repositoryRepository;

    // ---- POST /api/repositories/index ----

    @Test
    void indexRejectsMissingOrBlankPath() throws Exception {
        postJson("/api/repositories/index", Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
        postJson("/api/repositories/index", Map.of("repositoryPath", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
    }

    @Test
    void indexRejectsRelativePath() throws Exception {
        postJson("/api/repositories/index", Map.of("repositoryPath", "some/relative/repo"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").value("repositoryPath must be an absolute path."));
    }

    @Test
    void indexRejectsControlCharacters(@TempDir Path tempDir) throws Exception {
        postJson("/api/repositories/index", Map.of("repositoryPath", tempDir + "\u0000/x"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
    }

    @Test
    void indexRejectsOverlongPath() throws Exception {
        postJson("/api/repositories/index", Map.of("repositoryPath", "/" + "a".repeat(5000)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
    }

    @Test
    void indexRejectsMissingDirectoryAndRegularFile(@TempDir Path tempDir) throws Exception {
        postJson("/api/repositories/index", Map.of("repositoryPath", tempDir.resolve("missing").toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details").value("repositoryPath must point to an existing directory."));

        Path file = Files.writeString(tempDir.resolve("file.txt"), "x");
        postJson("/api/repositories/index", Map.of("repositoryPath", file.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void indexRejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/api/repositories/index")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"repositoryPath\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid request"));
    }

    @Test
    void indexNormalizesPathAndReusesRepository(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("norm-repo");
        Files.createDirectories(repo.resolve("src"));
        Files.writeString(repo.resolve("src/App.java"), "class App {}\n");

        String unnormalized = tempDir + "/./norm-repo/src/..";
        var queued = postJson("/api/repositories/index", Map.of("repositoryPath", unnormalized))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.repositoryPath").value(repo.toString()))
                .andReturn();
        String jobId = objectMapper.readTree(queued.getResponse().getContentAsString()).get("jobId").asText();
        IndexingTestSupport.awaitJob(indexingService, jobId);

        // Re-indexing by the plain spelling updates the same repository row.
        IndexingTestSupport.indexAndAwait(mockMvc, objectMapper, indexingService, repo.toString());
        assertThat(repositoryRepository.findAll().stream()
                .filter(r -> r.getPath().equals(repo.toString())).count()).isEqualTo(1);
    }

    @Test
    void indexFollowsSymlinkedRepositoryRoot(@TempDir Path tempDir) throws Exception {
        Path real = tempDir.resolve("real-repo");
        Files.createDirectories(real.resolve("src"));
        Files.writeString(real.resolve("src/App.java"), "class App { void run() {} }\n");
        Path link = tempDir.resolve("linked-repo");
        assumeSymlink(link, real);

        var job = IndexingTestSupport.indexAndAwait(mockMvc, objectMapper, indexingService, link.toString());
        assertThat(job.repositoryPath()).isEqualTo(link.toString());
        assertThat(job.files()).extracting(RepositoryFileMetadata::relativePath).containsExactly("src/App.java");

        // The source viewer accepts the same symlinked root.
        mockMvc.perform(get("/api/source")
                        .param("repositoryPath", link.toString())
                        .param("fileRelativePath", "src/App.java"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filePath").value("src/App.java"));
    }

    @Test
    void indexSkipsFileSymlinksThatLeaveTheRepository(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        Files.createDirectories(repo.resolve("src"));
        Files.writeString(repo.resolve("src/App.java"), "class App {}\n");
        Path outside = Files.writeString(tempDir.resolve("Secret.java"), "class Secret {}\n");
        assumeSymlink(repo.resolve("src/Leak.java"), outside);
        Files.createSymbolicLink(repo.resolve("src/Alias.java"), repo.resolve("src/App.java"));

        var job = IndexingTestSupport.indexAndAwait(mockMvc, objectMapper, indexingService, repo.toString());
        assertThat(job.files()).extracting(RepositoryFileMetadata::relativePath)
                .containsExactly("src/Alias.java", "src/App.java");

        // The source viewer draws the same line: inside links work, escaping links do not.
        sourceRequest(repo, "src/Alias.java").andExpect(status().isOk());
        sourceRequest(repo, "src/Leak.java").andExpect(status().isNotFound());
    }

    // ---- GET /api/source ----

    @Test
    void sourceRejectsMalformedFilePaths(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        for (String bad : new String[] {"../outside.java", "src/../../outside.java", "/etc/passwd.java",
                "C:\\\\Windows\\\\x.java", "src\\\\..\\\\..\\\\x.java", "src/App.java\u0000"}) {
            sourceRequest(repo, bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.field").value("fileRelativePath"));
        }
    }

    @Test
    void sourceRejectsUnsupportedFileType(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        sourceRequest(repo, "notes.txt").andExpect(status().isBadRequest());
    }

    @Test
    void sourceRejectsInvalidLineRanges(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        source(repo, "src/App.java", "0", "1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("startLine"));
        source(repo, "src/App.java", "3", "2").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("endLine"));
        source(repo, "src/App.java", "abc", "2").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("startLine"));
        source(repo, "src/App.java", "99", "100").andExpect(status().isBadRequest());
    }

    @Test
    void sourceClampsEndLineAndDefaultsToStartLine(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        source(repo, "src/App.java", "2", "500").andExpect(status().isOk())
                .andExpect(jsonPath("$.endLine").value(4));
        mockMvc.perform(get("/api/source")
                        .param("repositoryPath", repo.toString())
                        .param("fileRelativePath", "src/App.java")
                        .param("startLine", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startLine").value(3))
                .andExpect(jsonPath("$.endLine").value(3));
    }

    @Test
    void sourceReturns404ForUnindexedRepositoryAndMissingFile(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        sourceRequest(tempDir.resolve("not-indexed"), "src/App.java").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
        sourceRequest(repo, "src/Missing.java").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.field").value("fileRelativePath"));
    }

    @Test
    void sourceRejectsDirectorySymlinkThatLeavesTheRepository(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        Path outsideDir = Files.createDirectories(tempDir.resolve("outside"));
        Files.writeString(outsideDir.resolve("Secret.java"), "class Secret {}\n");
        assumeSymlink(repo.resolve("linked"), outsideDir);
        sourceRequest(repo, "linked/Secret.java").andExpect(status().isNotFound());
    }

    @Test
    void sourceRequiresParameters() throws Exception {
        mockMvc.perform(get("/api/source").param("fileRelativePath", "src/App.java"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
    }

    // ---- GET /api/chunks ----

    @Test
    void chunksRejectInvalidPaging(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        chunks(repo, "-1", "20").andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("page"));
        chunks(repo, "0", "0").andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("size"));
        chunks(repo, "0", "101").andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("size"));
        chunks(repo, "0", "100").andExpect(status().isOk());
        chunks(repo, String.valueOf(Integer.MAX_VALUE), "100").andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void chunksRejectBadFileFilterAndUnknownRepository(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        mockMvc.perform(get("/api/chunks").param("repositoryPath", repo.toString())
                        .param("fileRelativePath", "../x.java"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/chunks").param("repositoryPath", tempDir.resolve("nope").toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/chunks").param("repositoryPath", "relative/repo"))
                .andExpect(status().isBadRequest());
    }

    // ---- POST /api/search/* and /api/ask ----

    @Test
    void searchEndpointsRejectOutOfRangeLimits(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        for (String endpoint : new String[] {"/api/search/keyword", "/api/search/vector",
                "/api/search/hybrid", "/api/search/reranked"}) {
            for (int limit : new int[] {0, -5, 101}) {
                postJson(endpoint, body("run", repo.toString(), limit))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.field").value("limit"));
            }
        }
    }

    @Test
    void searchUsesDefaultLimitWhenAbsentAndRejectsUnknownRepository(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        postJson("/api/search/keyword", body("run", repo.toString(), null)).andExpect(status().isOk());
        postJson("/api/search/keyword", body("run", tempDir.resolve("nope").toString(), 5))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
        postJson("/api/search/hybrid", body("run", "not/absolute", 5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
        postJson("/api/search/vector", body("x".repeat(5000), repo.toString(), 5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("query"));
    }

    @Test
    void askRejectsInvalidRequests(@TempDir Path tempDir) throws Exception {
        Path repo = indexedRepository(tempDir);
        postJson("/api/ask", body("what runs?", repo.toString(), 11))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("limit"));
        postJson("/api/ask", body("what runs?", repo.toString(), 0))
                .andExpect(status().isBadRequest());
        postJson("/api/ask", body(" ", repo.toString(), 5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("query"));
        postJson("/api/ask", body("what runs?", "../repo", 5))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("repositoryPath"));
        postJson("/api/ask", body("what runs?", tempDir.resolve("nope").toString(), 5))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not found"));
    }

    // ---- helpers ----

    private Path indexedRepository(Path tempDir) throws IOException {
        Path repo = tempDir.resolve("validated-repo");
        Files.createDirectories(repo.resolve("src"));
        Files.writeString(repo.resolve("src/App.java"), "package demo;\nclass App {\n  void run() {}\n}\n");
        Files.writeString(repo.resolve("notes.txt"), "not source\n");
        repositoryRepository.save(new RepositoryEntity(repo.toString(), "validated-repo"));
        return repo;
    }

    private static void assumeSymlink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException | SecurityException ex) {
            assumeTrue(false, "symbolic links are not supported here: " + ex.getMessage());
        }
    }

    private ResultActions postJson(String path, Object payload) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload)));
    }

    private static Map<String, Object> body(String query, String repositoryPath, Integer limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        body.put("repositoryPath", repositoryPath);
        if (limit != null) body.put("limit", limit);
        return body;
    }

    private ResultActions sourceRequest(Path repo, String file) throws Exception {
        return mockMvc.perform(get("/api/source")
                .param("repositoryPath", repo.toString())
                .param("fileRelativePath", file));
    }

    private ResultActions source(Path repo, String file, String start, String end) throws Exception {
        return mockMvc.perform(get("/api/source")
                .param("repositoryPath", repo.toString())
                .param("fileRelativePath", file)
                .param("startLine", start)
                .param("endLine", end));
    }

    private ResultActions chunks(Path repo, String page, String size) throws Exception {
        return mockMvc.perform(get("/api/chunks")
                .param("repositoryPath", repo.toString())
                .param("page", page)
                .param("size", size));
    }
}
