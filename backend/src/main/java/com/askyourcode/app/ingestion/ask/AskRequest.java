package com.askyourcode.app.ingestion.ask;

/** {@code limit} is optional; when absent the default ask limit is used. */
public record AskRequest(String query, String repositoryPath, Integer limit) {
}
