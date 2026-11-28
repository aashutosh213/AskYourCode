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
public class KeywordSearchController {

    private final KeywordSearchService keywordSearchService;

    private final IndexedRepositoryLookup repositoryLookup;

    public KeywordSearchController(KeywordSearchService keywordSearchService, IndexedRepositoryLookup repositoryLookup) {
        this.keywordSearchService = keywordSearchService;
        this.repositoryLookup = repositoryLookup;
    }

    @PostMapping("/keyword")
    public ResponseEntity<KeywordSearchResult> searchKeyword(@RequestBody VectorSearchRequest request) {
        ValidatedSearch search = ValidatedSearch.of(request, repositoryLookup);
        return ResponseEntity.ok(keywordSearchService.search(search.query(), search.repositoryPath(), search.limit()));
    }
}
