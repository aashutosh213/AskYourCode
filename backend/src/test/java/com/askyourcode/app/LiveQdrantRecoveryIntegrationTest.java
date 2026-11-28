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
 * Recovery of a lost Qdrant collection during a normal (incremental) re-index.
 *
 * <p>Needs real Ollama embeddings: with the pseudo-embedding fallback enabled, every
 * stored vector is regenerated and pushed on each run, which hides incremental
 * behaviour. Skips when Qdrant or Ollama with {@code nomic-embed-text} is unavailable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "qdrant.enabled=true",
        "qdrant.url=http://localhost:6333",
        "qdrant.grpc-port=6334",
        "ollama.embedding.fallback-enabled=false"
})
class LiveQdrantRecoveryIntegrationTest {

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
    void rebuildsAMissingCollectionCompletelyWhenFilesAlsoChanged(@TempDir Path tempDir) throws Exception {
        Path repoDir = tempDir.resolve("live-qdrant-recovery-repo");
        Path sourceDir = repoDir.resolve("src/main/java/com/example");
        Files.createDirectories(sourceDir);
        Files.writeString(sourceDir.resolve("AuthService.java"), """
                package com.example;
                public class AuthService {
                    public boolean validateToken(String token) { return token != null; }
                }
                """);
        Path changedFile = sourceDir.resolve("OrderService.java");
        Files.writeString(changedFile, """
                package com.example;
                public class OrderService {
                    public int countOrders() { return 0; }
                }
                """);
        String repoPath = repoDir.toString();
        String collection = QdrantCollectionNames.forRepositoryPath(repoPath);

        try {
            IndexingTestSupport.indexAndAwait(mockMvc, objectMapper, indexingService, repoPath);
            long indexedPoints = pointCount(collection);
            assertThat(indexedPoints).isGreaterThan(2);

            // Lose the collection and change one file before the next normal re-index.
            qdrant(HttpRequest.newBuilder(qdrantUri("/collections/" + collection)).DELETE().build());
            Files.writeString(changedFile, Files.readString(changedFile) + "// edited\n");

            RepositoryIndexJob job = IndexingTestSupport.indexAndAwait(
                    mockMvc, objectMapper, indexingService, repoPath);

            assertThat(job.status()).isEqualTo("COMPLETED");
            // The unchanged AuthService vectors must be restored, not only the changed file's.
            assertThat(pointCount(collection)).isEqualTo(indexedPoints);
        } finally {
            qdrant(HttpRequest.newBuilder(qdrantUri("/collections/" + collection)).DELETE().build());
        }
    }

    private long pointCount(String collection) throws Exception {
        String body = qdrant(HttpRequest.newBuilder(qdrantUri("/collections/" + collection)).GET().build());
        return objectMapper.readTree(body).path("result").path("points_count").asLong();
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
