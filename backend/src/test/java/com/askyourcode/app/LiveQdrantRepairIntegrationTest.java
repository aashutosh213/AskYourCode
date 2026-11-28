package com.askyourcode.app;

import com.askyourcode.app.ingestion.RepositoryIndexJob;
import com.askyourcode.app.ingestion.RepositoryIndexingService;
import com.askyourcode.app.ingestion.embedding.QdrantCollectionNames;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Repair of a Qdrant collection that still exists but has lost points. A normal
 * re-index only pushes changed files, so without the point-count check the missing
 * vectors would stay missing until a forced re-index. Skips when Qdrant or Ollama with
 * {@code nomic-embed-text} is unavailable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "qdrant.enabled=true",
        "qdrant.url=http://localhost:6333",
        "qdrant.grpc-port=6334",
        "ollama.embedding.fallback-enabled=false"
})
class LiveQdrantRepairIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RepositoryIndexingService indexingService;

    @BeforeAll
    static void requireLiveServices() {
        IndexingTestSupport.assumeQdrantAvailable();
        IndexingTestSupport.assumeOllamaEmbeddingModelAvailable();
    }

    @Test
    void restoresPointsMissingFromAnExistingCollectionWithoutForce(@TempDir Path tempDir) throws Exception {
        Path repoDir = tempDir.resolve("live-qdrant-repair-repo");
        Path sourceDir = repoDir.resolve("src/main/java/com/example");
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("AuthService.java"), """
                package com.example;
                public class AuthService {
                    public boolean validateToken(String token) { return token != null; }
                    public void revoke(String token) { }
                }
                """);
        String repoPath = repoDir.toString();
        String collection = QdrantCollectionNames.forRepositoryPath(repoPath);

        try {
            IndexingTestSupport.indexAndAwait(mockMvc, objectMapper, indexingService, repoPath);
            long indexedPoints = pointCount(collection);
            assertThat(indexedPoints).isGreaterThan(1);

            // Remove every point but keep the collection, with no file changes.
            qdrant(HttpRequest.newBuilder(qdrantUri("/collections/" + collection + "/points/delete?wait=true"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"filter\":{}}")).build());
            assertThat(pointCount(collection)).isZero();

            RepositoryIndexJob job = IndexingTestSupport.indexAndAwait(
                    mockMvc, objectMapper, indexingService, repoPath);

            assertThat(job.message()).contains("Rebuilt the vector collection: it had 0 point(s)");
            assertThat(pointCount(collection)).isEqualTo(indexedPoints);

            // Counts now match, so a further re-index leaves the collection alone.
            RepositoryIndexJob again = IndexingTestSupport.indexAndAwait(
                    mockMvc, objectMapper, indexingService, repoPath);
            assertThat(again.message()).doesNotContain("Rebuilt");
        } finally {
            qdrant(HttpRequest.newBuilder(qdrantUri("/collections/" + collection)).DELETE().build());
        }
    }

    private long pointCount(String collection) throws Exception {
        String body = qdrant(HttpRequest.newBuilder(qdrantUri("/collections/" + collection + "/points/count"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"exact\":true}")).build());
        return objectMapper.readTree(body).path("result").path("count").asLong();
    }

    private static URI qdrantUri(String path) {
        // 127.0.0.1 rather than localhost: rootless container port forwarding may
        // reset IPv6 loopback connections.
        return URI.create("http://127.0.0.1:6333" + path);
    }

    private static String qdrant(HttpRequest request) throws Exception {
        HttpResponse<String> response = HttpClient.newHttpClient()
                .send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return response.body();
    }
}
