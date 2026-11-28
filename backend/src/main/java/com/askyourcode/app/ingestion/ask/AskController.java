package com.askyourcode.app.ingestion.ask;

import com.askyourcode.app.ingestion.validation.IndexedRepositoryLookup;
import com.askyourcode.app.ingestion.validation.RequestValidation;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
@RequestMapping("/api")
public class AskController {
    private final AskJobService askJobService;
    private final IndexedRepositoryLookup repositoryLookup;

    public AskController(AskJobService askJobService,
                         IndexedRepositoryLookup repositoryLookup) {
        this.askJobService = askJobService;
        this.repositoryLookup = repositoryLookup;
    }

    @PostMapping("/ask")
    public ResponseEntity<AskJob> ask(@RequestBody AskRequest request) {
        String query = RequestValidation.requireQuery(request.query());
        int limit = RequestValidation.resolveLimit(request.limit(),
                RequestValidation.DEFAULT_ASK_LIMIT, RequestValidation.MAX_ASK_LIMIT);
        var repository = repositoryLookup.require(request.repositoryPath());
        AskRequest resolved = new AskRequest(query, repository.getPath(), limit);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(askJobService.submit(resolved, limit));
    }

    @org.springframework.web.bind.annotation.GetMapping("/ask/jobs/{jobId}")
    public ResponseEntity<AskJob> getAskJob(@org.springframework.web.bind.annotation.PathVariable String jobId) {
        AskJob job = askJobService.get(jobId);
        return job == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(job);
    }
}
