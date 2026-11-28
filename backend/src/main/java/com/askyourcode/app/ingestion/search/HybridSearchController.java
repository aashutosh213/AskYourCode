package com.askyourcode.app.ingestion.search;

import com.askyourcode.app.ingestion.embedding.VectorSearchRequest;
import com.askyourcode.app.ingestion.validation.IndexedRepositoryLookup;
import com.askyourcode.app.ingestion.validation.ValidatedSearch;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
public class HybridSearchController {

    private final HybridSearchService hybridSearchService;

    private final IndexedRepositoryLookup repositoryLookup;

    public HybridSearchController(HybridSearchService hybridSearchService, IndexedRepositoryLookup repositoryLookup) {
        this.hybridSearchService = hybridSearchService;
        this.repositoryLookup = repositoryLookup;
    }

    @PostMapping("/hybrid")
    public ResponseEntity<HybridSearchResult> searchHybrid(@RequestBody VectorSearchRequest request) {
        ValidatedSearch search = ValidatedSearch.of(request, repositoryLookup);
        return ResponseEntity.ok(hybridSearchService.search(search.query(), search.repositoryPath(), search.limit()));
    }
}
