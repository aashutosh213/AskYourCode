package com.askyourcode.app.ingestion.validation;

import com.askyourcode.app.ingestion.model.RepositoryEntity;
import com.askyourcode.app.ingestion.repo.RepositoryEntityRepository;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * Validates a repository path from a request and finds the indexed repository
 * it names. The exact spelling is tried first so repositories stored before
 * paths were normalized still resolve, then the normalized absolute path.
 */
@Component
public class IndexedRepositoryLookup {

    private final RepositoryEntityRepository repositoryRepository;

    public IndexedRepositoryLookup(RepositoryEntityRepository repositoryRepository) {
        this.repositoryRepository = repositoryRepository;
    }

    public RepositoryEntity require(String rawRepositoryPath) {
        Path normalized = RequestValidation.requireRepositoryPath(rawRepositoryPath);
        return repositoryRepository.findByPath(rawRepositoryPath)
                .or(() -> repositoryRepository.findByPath(normalized.toString()))
                .orElseThrow(() -> InvalidRequestException.notFound("repositoryPath",
                        "Repository is not indexed. Index this path with POST /api/repositories/index first."));
    }
}
