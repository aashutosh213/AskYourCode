package com.askyourcode.app.ingestion.validation;

import com.askyourcode.app.ingestion.embedding.VectorSearchRequest;

/** A search request after validation: the query, the indexed repository's stored path, and a bounded limit. */
public record ValidatedSearch(String query, String repositoryPath, int limit) {

    public static ValidatedSearch of(VectorSearchRequest request, IndexedRepositoryLookup lookup) {
        String query = RequestValidation.requireQuery(request.getQuery());
        int limit = RequestValidation.resolveLimit(request.getLimit(),
                RequestValidation.DEFAULT_SEARCH_LIMIT, RequestValidation.MAX_SEARCH_LIMIT);
        String repositoryPath = lookup.require(request.getRepositoryPath()).getPath();
        return new ValidatedSearch(query, repositoryPath, limit);
    }

    public VectorSearchRequest toRequest() {
        return new VectorSearchRequest(query, repositoryPath, limit);
    }
}
