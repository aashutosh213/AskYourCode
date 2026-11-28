# AskYourCode Project State

## Current Phase

All phases (0–12) are complete as of 2026-11-28. Phase 12 closed with
incremental-indexing repair (point-count reconciliation of existing Qdrant
collections), per-file tolerance of Java syntax errors, JS/TS `parent_symbol`,
and a relevance floor for `/api/ask`, all live-verified. Remaining work is the
labelled benchmark run and optional improvements in `.ai/TODO.md`.

## Overall Progress

- Phase 0: COMPLETED
- Phase 1: COMPLETED
- Phase 2: COMPLETED
- Phase 3: COMPLETED
- Phase 4: COMPLETED
- Phase 5: COMPLETED (live-verified 2026-11-28)
- Phase 6: COMPLETED
- Phase 7: COMPLETED
- Phase 8: COMPLETED
- Phase 9: COMPLETED
- Phase 10: COMPLETED
- Phase 11: COMPLETED
- Phase 12: COMPLETED (live-verified 2026-11-28)

## What Works

- Spring Boot health and local repository indexing endpoints.
- Repository scanning with generated/dependency directory filtering.
- File, chunk, embedding, and indexing-job persistence in local PostgreSQL;
  H2 remains available for self-contained tests.
- Embedding records retain a model key; re-indexing refreshes vectors whose
  model key differs from the configured Ollama model.
- Java AST parsing with JavaParser for methods and constructors.
- Conservative semantic declaration chunking for JavaScript, TypeScript, and
  Python.
- Chunk retrieval with pagination and file filtering.
- Local Ollama embedding integration; deterministic SHA-256 placeholder
  embeddings are disabled by default and opt-in for tests.
- Qdrant OSS indexing and vector search when Qdrant is reachable and enabled.
- Lucene BM25 keyword search.
- Reciprocal-rank-fusion hybrid retrieval.
- Explainable deterministic local reranking.
- `/api/ask` selects distinct, provenance-preserving chunks within a configurable
  character budget and numbers citations only for selected context.
- Local Ollama `/api/ask` generation with numbered source citations.
- Offline retrieval metrics for Recall@K, Precision@K, MRR, and average
  per-query latency.
- Backend unit/integration coverage that does not require unavailable external
  local services. Last full `mvn test` run (2026-11-28, live services up): 73
  tests, 0 failures, 0 skipped. The four live-Qdrant classes skip when Qdrant
  (and, for recovery/repair, Ollama with `nomic-embed-text`) is not reachable.
- Normal re-indexing compares the Qdrant collection's exact point count with the
  stored embeddings and rebuilds the collection from them on a mismatch.
- A Java file with a syntax error is skipped and listed in the completed job's
  message; it is re-parsed once its content changes.
- JS/TS class, interface, and enum members record `parent_symbol`.
- `/api/ask` keeps vector hits only at or above `ASK_MIN_VECTOR_SIMILARITY`
  (default 0.56) cosine similarity; off-topic questions with no keyword hit get
  the insufficient-evidence result without calling Ollama.

## Partially Implemented

- Frontend Next.js/TypeScript/Tailwind repository, indexing, search, ask, and
  citation source-viewer workflows are implemented.
- PostgreSQL with Flyway is the normal local metadata store; H2 is used by the
  self-contained test configuration.
- Indexing runs asynchronously and persists scanning, parsing, chunking,
  embedding, storage, completion, and failure stages, plus parser failure
  details.
- Index retries and forced re-indexing replace repository metadata after
  scanning succeeds when changes exist. Normal
  re-indexing hashes files, reuses unchanged file/chunk/embedding records,
  reparses only new or changed files, and reconciles only the affected Qdrant
  point IDs. Git repositories record the indexed HEAD commit.
- The deterministic reranker is a baseline; a local cross-encoder is future
  work.

## Broken

- No known core backend compilation or unit-test defect. The previous
  indexing/search test failures came from tests asserting on queued work before
  the background job finished; they now wait for job completion.

## Current Task

None in progress. See `.ai/TODO.md` (Next) for the remaining backlog.

## Last Completed Task

- Phase 12 completion (2026-11-28): Qdrant point-count repair
  (`RepositoryIndexingService.reconcileCollectionSize`,
  `QdrantEmbeddingClient.countPoints`, `LiveQdrantRepairIntegrationTest`);
  Java syntax errors skip only the file (`CodeParserService.parse` /
  `ParseResult`); JS/TS `parent_symbol`; `/api/ask` vector-similarity floor
  (`ask.min-vector-similarity`, calibrated on live scores). `mvn test`: 73
  passing, none skipped. Live run: incremental re-index 34.5 s; 40 deleted
  points restored by a normal re-index (511 → 551); broken-file repo completed
  with 1 file skipped; 4 of 5 off-topic questions returned insufficient evidence.

## Earlier Completed Task

- Local stack verification (2026-11-28): ran PostgreSQL 16, Qdrant 1.10.1, and
  Ollama with Podman; Flyway V1–V7, full and incremental indexing, all search
  modes, `/api/ask`, and `npm ci` + `next build` verified. Fixed incomplete
  Qdrant recovery when the collection is missing and files changed
  (`RepositoryIndexingService`, `LiveQdrantRecoveryIntegrationTest`).
  `mvn test`: 66 passing, none skipped. Record:
  `.ai/evaluation/local-stack-verification-2026-11-28.md`.

## Previous Completed Task

- Request and path validation (2026-11-28): shared `validation` package
  (`RequestValidation`, `RepositoryPaths`, `IndexedRepositoryLookup`,
  `ApiExceptionHandler`); consistent 400/404 JSON errors across endpoints;
  symlink handling unified between indexing and the source viewer; 21 endpoint
  tests in `RequestValidationEndpointTest`. `mvn test`: 63 passing.

- Retrieval quality changes (planned and implemented on 2026-10-10):
  - Java class, interface, enum, and record header chunks; `parent_symbol`
    persisted for Java members and Python nested definitions (Flyway V7).
  - Enriched `search_document:` embedding text with file path and qualified
    symbol; `search_query:` prefix for queries; model key carries
    `enriched-v2`, so existing vectors are regenerated on re-index.
  - Indexing pushes regenerated vectors for unchanged files to Qdrant.
  - Question/function words removed from BM25 and reranking query terms;
    identifier overlap is a graded token ratio.
  - Java parsing fix: JavaParser upgraded to 3.28.2 so repositories using
    Java 21 syntax index correctly; syntax errors now fail the job with messages.
  - Oversized symbols are split into line windows of at most 3,000 characters
    (the embedding model rejects inputs over 2048 tokens); embedded text is capped
    at 4,000 characters; expression-bodied arrows end at their body.
  - Backend tests: 44 tests, 0 failures (28 before). Test contexts now use a
    unique in-memory H2 database to avoid cross-context ID collisions.
  - Not measured: Ollama, Qdrant, and PostgreSQL were not reachable, so the
    labelled benchmark has not been run before or after these changes.

- Fixed the failing backend test suite. Indexing, reranked search, and chunk
  tests now wait for their background job (`IndexingTestSupport` in
  `backend/src/test/java/com/askyourcode/app/`) before asserting, and the
  reranked assertions read the completed `SearchJob.result`. The two live
  Qdrant test classes skip when Qdrant is unreachable. Result: 28 tests pass.

- `/api/ask` now returns a deterministic insufficient-evidence result without
  calling Ollama when no usable chunks fit. The response exposes an
  `insufficientEvidence` flag, the frontend explains the state, and generated
  citation markers outside the selected source set are replaced with an
  unverified marker. Backend compilation passed; focused behavior tests remain
  outstanding.
- Added a bounded ask-context builder with a configurable character cap,
  duplicate-chunk removal, whole-chunk selection, stable retrieval ordering,
  and citation numbering based only on selected chunks. Backend compilation
  passed; behavior tests remain part of the follow-up verification.
- Added SHA-256 content hashes to file metadata and a monotonically increasing
  repository index version. Re-indexing now keeps unchanged file/chunk records,
  reparses new/changed files, removes deleted files and dependent records, and
  reconciles Qdrant point IDs for changed/deleted files while upserting only
  changed-file vectors. Git HEAD is stored as snapshot provenance. Hashes,
  version, and commit are committed transactionally after successful indexing,
  so interrupted files are retried. A missing collection is repopulated from
  stored vectors.
- Tightened indexing failure reporting: executor rejection and failure-status
  persistence errors are handled, Qdrant connectivity errors are no longer
  mistaken for a missing collection, interrupted Qdrant calls restore the
  interrupt flag, and embedding/vector failures include file-level details.
- Split parser output from chunk persistence: source parsing returns structured
  declarations, then a dedicated chunking service persists them under a
  separately recorded CHUNKING stage before embedding.
- Made indexing retries and forced re-indexes idempotent by clearing prior
  embeddings, chunks, and files, then rebuilding the repository's Qdrant
  collection from the fresh scan. Qdrant point storage failures now fail the
  indexing job instead of being reported as successful.
- Moved repository discovery into the asynchronous indexing job lifecycle and
  persistently report SCANNING plus the discovered file list/count. Forced
  re-indexing clears prior records only after scanning succeeds.
- Added a standalone labelled source-search benchmark with 15 queries and
  comparison of keyword, vector, hybrid, and reranked modes.
- Extended the benchmark runner to report Precision@K and average query
  latency alongside Recall@K and MRR.
- Persisted model keys for generated embeddings and regenerate vectors when
  re-indexing detects a configured-model mismatch or legacy record.
- Normalized BM25 and reranking text for case-insensitive camelCase and
  PascalCase matching.
- Disabled placeholder embeddings by default; made failed embedding generation
  fail indexing and surfaced unavailable vector retrieval in search responses.
- Persisted indexing job stages and surfaced per-file parser failures while
  continuing to inspect the remaining files.
- Implemented the frontend repository indexing, search-mode, local ask, result,
  citation, error, and backend-proxy workflows.
- Added a repository-scoped, path-safe source endpoint and citation viewer with
  highlighted line ranges.
- Added JavaScript/TypeScript declaration parsing for classes, interfaces,
  types, functions, arrow functions, and methods.
- Added Python indentation-aware class and function parsing.
- Added parser tests for brace-based and indentation-based languages.
- Updated architecture, TODO, and decision records to reflect the real
  implementation and remaining work.

## Next Recommended Task

With the services running (see the verification record for Podman commands),
run the labelled benchmark at commit
`8689c4a` (baseline) and at the current commit, both after re-indexing, and
record Recall@K, Precision@K, MRR, and latency in `.ai/evaluation`.

## Current Architecture

- Frontend: Next.js + TypeScript + Tailwind workflow UI for indexing, search,
  local ask, result evidence, citations, and highlighted source viewing. Next rewrites proxy `/api/*` to
  the local Spring Boot service during development.
- Backend: Java 21 + Spring Boot modular monolith.
- Metadata: local PostgreSQL with Flyway migrations; H2 for tests.
- Vector store: local Qdrant OSS.
- Keyword search: Apache Lucene BM25.
- Embeddings and generation: local Ollama only. Placeholder embedding fallback
  is opt-in; hybrid search reports unavailable vector retrieval and retains
  keyword candidates.
- Ingestion: path validation -> scan -> language detection -> parse ->
  semantic chunks -> embeddings -> Qdrant.
- Retrieval: BM25 and vector search independently -> RRF hybrid fusion ->
  deterministic reranking.
- Generation: retrieved context -> local Ollama -> answer plus citations.
  Ask retrieval drops vector hits below `ASK_MIN_VECTOR_SIMILARITY` (default
  0.56; 0 disables it); keyword hits are always kept.
  Ask context is de-duplicated and bounded by `ASK_CONTEXT_MAX_CHARACTERS`
  (default 12,000); the cap counts characters, not tokenizer-specific tokens.
  If no usable chunk fits, `/api/ask` returns an insufficient-evidence result
  without calling Ollama. Unsupported generated citation markers are labeled
  unverified.

## Important Technical Details

- Supported source languages: Java, JavaScript, TypeScript, and Python.
- Java uses JavaParser; the other languages use a conservative local parser
  that does not execute repository code.
- Qdrant collection names are derived from repository paths for isolation.
- Embedding dimension is 768 for `nomic-embed-text`.
- Embeddings are stored as JSON with a model key in PostgreSQL and as vectors
  with source provenance payloads in Qdrant.
- Lucene indexes are rebuilt per repository search in the current design.
- Retrieval and generation remain separate so retrieval can be evaluated
  without an LLM.
- No paid API, hosted model, hosted vector database, or required API key is
  part of the architecture.

## Known Problems

- Retrieval changes from 2026-10-10 are unmeasured against live services.
  Re-index each repository after upgrading: stored vectors without the
  `enriched-v2` model key are regenerated, and query prefixes only match
  re-indexed vectors. Compare against the pre-change commit `8689c4a` with the
  labelled benchmark.
- The Qdrant push for files whose embeddings were regenerated without a file
  change has no automated test; it needs live Qdrant and Ollama to verify.
- JS/TS `parent_symbol` is only filled when a file is re-parsed: unchanged files
  indexed before 2026-11-28 keep a null parent until they change or the
  repository is re-indexed with `force=true`.
- The ask relevance floor only filters vector hits. An off-topic question that
  shares a common word with the code ("how do I change a car tyre" → "change")
  still gets BM25 evidence and an answer. The 0.56 threshold was calibrated on
  12 queries for `nomic-embed-text`; re-calibrate if the embedding model changes.
- Point-count repair detects missing or extra points, not a collection whose
  count matches but whose contents differ (e.g. one lost point plus one orphan).
- Search quality has not yet been measured on the new 15-query labelled
  repository benchmark. The runner does not yet measure citation correctness,
  and live Qdrant/Ollama comparisons remain environment-dependent.
- SHA-256 pseudo-embeddings are disabled by default and can only be enabled
  explicitly with `OLLAMA_EMBEDDING_FALLBACK_ENABLED=true`; they are for
  deterministic tests and do not provide semantic similarity. Re-indexing
  replaces legacy or mismatched embedding records when the Ollama model is
  available.
- Keyword retrieval previously treated code identifiers as case-sensitive
  whitespace tokens, so query casing and camelCase boundaries could miss
  relevant chunks. Search normalization now lowercases and splits identifier
  boundaries for BM25 and deterministic reranking.
- With rootless Podman, `localhost:6333` over IPv6 resets; use `127.0.0.1` with
  curl. Java resolves `localhost` to IPv4 and is unaffected.
- Live Qdrant test classes leave their temporary collections in Qdrant.
- `npm audit` reports 4 frontend vulnerabilities (1 critical), unaddressed.
- The default chat model `qwen2.5-coder:0.5b` cites correctly but its
  explanations can be inaccurate.
- Git HEAD is recorded for provenance, while file content hashes remain the
  correctness check so dirty working-tree edits are indexed too.
- Test helpers wait on background jobs; any new test that indexes or searches
  must use `IndexingTestSupport` rather than assert right after the POST.
- Live Qdrant tests are skipped, not run, without a local Qdrant on
  `localhost:6333`; a skipped run is not evidence of live Qdrant behavior.

## Important Decisions

- Free/local-only architecture.
- Modular monolith instead of microservices.
- Qdrant OSS for vectors and PostgreSQL for normal local metadata storage.
- H2 used for self-contained development tests.
- Ollama is the local embedding/generation adapter.
- Retrieval remains independent from generation.
- Deterministic reranking is the current no-model baseline.
- JavaParser plus conservative dependency-free parsers for the supported
  languages.
- Provenance is preserved through retrieval and generation for citations.

## Development Commands

- Backend compile: `cd backend && mvn clean compile`
- Focused parser test: `cd backend && mvn -q -Dtest=CodeParserServiceTest test`
- Backend tests: `cd backend && mvn test`
- Backend run: `cd backend && mvn spring-boot:run`
- Infrastructure: `cd infrastructure && docker-compose up -d`
- Embedding model: `docker exec -it askyourcode-ollama ollama pull nomic-embed-text`
- Chat model: pull the configured `ollama.chat.model` locally before `/api/ask`.

## Environment Requirements

- Java 21
- Maven
- Node.js 20+
- Docker Engine/Compose or Podman/Compose
- PostgreSQL local (normal metadata store)
- Qdrant OSS local
- Ollama local
- `nomic-embed-text` for embeddings
- A locally downloaded open-source Ollama chat model

## Current API Endpoints

- `GET /api/health`
- `POST /api/repositories/index`
- `GET /api/chunks`
- `POST /api/search/keyword`
- `POST /api/search/vector`
- `POST /api/search/hybrid`
- `POST /api/search/reranked`
- `POST /api/ask`
- `GET /api/source`

## Files Changed in the Most Recent Task

- `backend/src/main/java/com/askyourcode/app/ingestion/CodeParserService.java`
- `backend/src/main/java/com/askyourcode/app/ingestion/RepositoryIndexingService.java`
- `backend/src/main/java/com/askyourcode/app/ingestion/embedding/QdrantEmbeddingClient.java`
- `backend/src/main/java/com/askyourcode/app/ingestion/embedding/VectorSearchService.java`
- `backend/src/main/java/com/askyourcode/app/ingestion/repo/EmbeddingRepository.java`
- `backend/src/main/java/com/askyourcode/app/ingestion/search/HybridSearchService.java`
- `backend/src/main/java/com/askyourcode/app/ingestion/ask/AskJobService.java`
- `backend/src/main/resources/application.properties`
- Tests: `CodeParserParentTest`, `HybridSearchServiceTest`,
  `RepositoryIngestionControllerTest`, `LiveQdrantRepairIntegrationTest` (new)
- `.ai/PROJECT_STATE.md`, `.ai/TODO.md`, `.ai/CHANGELOG.md`
