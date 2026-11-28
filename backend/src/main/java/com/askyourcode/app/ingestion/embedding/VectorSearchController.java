package com.askyourcode.app.ingestion.embedding;

import org.springframework.http.ResponseEntity;
import com.askyourcode.app.ingestion.validation.IndexedRepositoryLookup;
import com.askyourcode.app.ingestion.validation.ValidatedSearch;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/search")
public class VectorSearchController {

    private final VectorSearchService vectorSearchService;

    private final IndexedRepositoryLookup repositoryLookup;

    public VectorSearchController(VectorSearchService vectorSearchService, IndexedRepositoryLookup repositoryLookup) {
        this.vectorSearchService = vectorSearchService;
        this.repositoryLookup = repositoryLookup;
    }

    @PostMapping("/vector")
    public ResponseEntity<VectorSearchResult> searchVector(@RequestBody VectorSearchRequest request) {
        ValidatedSearch search = ValidatedSearch.of(request, repositoryLookup);
        return ResponseEntity.ok(vectorSearchService.search(search.query(), search.repositoryPath(), search.limit()));
    }
}
