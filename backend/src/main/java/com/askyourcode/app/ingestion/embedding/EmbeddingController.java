package com.askyourcode.app.ingestion.embedding;

import com.askyourcode.app.ingestion.validation.IndexedRepositoryLookup;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EmbeddingController {

    private final QdrantEmbeddingClient qdrantClient;
    private final IndexedRepositoryLookup repositoryLookup;

    @Autowired
    public EmbeddingController(org.springframework.beans.factory.ObjectProvider<QdrantEmbeddingClient> clientProvider,
                               IndexedRepositoryLookup repositoryLookup) {
        this.qdrantClient = clientProvider.getIfAvailable();
        this.repositoryLookup = repositoryLookup;
    }

    @PostMapping("/api/embeddings/push")
    public ResponseEntity<String> pushEmbeddings(@RequestParam String repositoryPath) {
        if (qdrantClient == null) {
            return ResponseEntity.status(503).body("Qdrant client not enabled; set qdrant.enabled=true to enable push.");
        }
        String storedPath = repositoryLookup.require(repositoryPath).getPath();
        String coll = QdrantCollectionNames.forRepositoryPath(storedPath);
        try {
            qdrantClient.pushAllEmbeddings(coll, storedPath);
            return ResponseEntity.accepted().body("Push started for collection: " + coll);
        } catch (Exception ex) {
            return ResponseEntity.status(500).body("Push failed: " + ex.getMessage());
        }
    }
}
