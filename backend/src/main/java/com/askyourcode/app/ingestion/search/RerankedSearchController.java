package com.askyourcode.app.ingestion.search;

import com.askyourcode.app.ingestion.embedding.VectorSearchRequest;
import com.askyourcode.app.ingestion.validation.IndexedRepositoryLookup;
import com.askyourcode.app.ingestion.validation.ValidatedSearch;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@RestController
@RequestMapping("/api/search")
public class RerankedSearchController {
    private final SearchJobService searchJobService;

    private final IndexedRepositoryLookup repositoryLookup;

    public RerankedSearchController(SearchJobService searchJobService, IndexedRepositoryLookup repositoryLookup) {
        this.searchJobService = searchJobService;
        this.repositoryLookup = repositoryLookup;
    }

    @PostMapping("/reranked")
    public ResponseEntity<SearchJob> searchReranked(@RequestBody VectorSearchRequest request) {
        ValidatedSearch search = ValidatedSearch.of(request, repositoryLookup);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(searchJobService.submit(search.toRequest(), search.limit()));
    }

    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<SearchJob> getSearchJob(@PathVariable String jobId) {
        SearchJob job = searchJobService.get(jobId);
        return job == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(job);
    }
}
