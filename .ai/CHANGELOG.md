# Changelog

## 2026-11-28 (Phase 12 completion)

### Added

- Normal re-indexing repairs an existing Qdrant collection whose exact point
  count differs from the stored embeddings by rebuilding it from them; the job
  message reports the rebuild. Test: `LiveQdrantRepairIntegrationTest`.
- `/api/ask` vector-similarity floor (`ASK_MIN_VECTOR_SIMILARITY`, default 0.56,
  0 disables). Off-topic questions with no keyword hit now return insufficient
  evidence without calling Ollama. `/api/search/*` endpoints are unchanged.
- JS/TS class, interface, and enum members record `parent_symbol`.

### Changed

- A Java file with a syntax error is skipped and listed in the completed job's
  message instead of failing the job. Read and path-safety errors still fail it.

### Verified

- Live stack: incremental re-index of this repository, repair of 40 deleted
  points, a broken-file repository, and on/off-topic questions (4 of 5
  off-topic rejected; "how do I change a car tyre" still answered via the BM25
  hit on "change"). `mvn test`: 73 passing, none skipped.

## 2026-11-28 (local stack verification)

### Fixed

- A normal re-index that found the repository's Qdrant collection missing and
  also had changed files recreated the collection with only the changed files'
  vectors, and later re-indexes never repaired it. A missing collection is now
  always rebuilt from every stored vector. Regression test:
  `LiveQdrantRecoveryIntegrationTest`.

### Verified

- Full local stack (PostgreSQL 16 + Flyway V1–V7, Qdrant 1.10.1, Ollama with
  `nomic-embed-text` and `qwen2.5-coder:0.5b`): indexing, incremental
  re-indexing, collection recovery, all four search modes, `/api/ask`, and the
  frontend production build. `mvn test`: 66 passing, none skipped. Details in
  `.ai/evaluation/local-stack-verification-2026-11-28.md`.

## 2026-11-28

### Added

- Frontend indexing progress panel: polls `GET /api/repositories/index/{jobId}`
  and shows a stage stepper (queued, scan, parse, chunk, embed, store, done),
  discovered-file count, elapsed time, the backend message, and the stage a
  failed job stopped in. Transient polling errors retry with backoff and are
  shown separately from job failures. Search and ask stay usable while
  indexing runs.

### Changed

- Request validation is shared across `/api/repositories/index`,
  `/api/source`, `/api/chunks`, `/api/search/*`, `/api/ask`, and
  `/api/embeddings/push`. Rejected requests return 400 (malformed input) or 404
  (repository/file not indexed) with `{"error", "field", "details"}`.
- Repository paths must be absolute, at most 4,096 characters, and free of
  control characters; they are normalized before lookup and storage. Lookups try
  the exact stored spelling first, so existing repositories still resolve.
- File paths must be relative and may not contain `..` segments. `limit` is
  optional; explicit values outside 1..100 (search) or 1..10 (ask) are rejected
  instead of being silently clamped. `/api/chunks` rejects `page < 0` and
  `size` outside 1..100. `/api/source` rejects `startLine < 1`,
  `endLine < startLine`, and a start past the end of the file; `endLine`
  defaults to `startLine` and is clamped to the file length.
- Search and chunk endpoints return 404 for a repository that is not indexed,
  matching `/api/ask` and `/api/source`.

### Fixed

- Indexing a symlinked repository root found no files, while the source viewer
  accepted the same root. Indexing now walks the root's real path.
- Indexing followed file symlinks that pointed outside the repository, storing
  and serving content the source viewer would refuse. Scanning, parsing, and the
  source viewer now share one real-path containment rule (`RepositoryPaths`).
- `POST /api/repositories/index` with a missing directory returned 500; it now
  returns 400.

## 2026-10-10

### Added

- Java class, interface, enum, and record chunks containing the declaration
  header, plus `parent_symbol` for Java members and Python nested definitions
  (Flyway V7).
- Enriched document embeddings (`search_document:` prefix with file path and
  qualified symbol) and `search_query:` prefixed query embeddings for
  nomic-embed-text. Embedding model keys carry a format version
  (`enriched-v2`).

### Changed

- Query terms drop common question and function words ("how", "does", "the",
  ...) for BM25 queries and reranking.
- Reranking scores identifier overlap as a graded token ratio instead of an
  all-or-nothing whole-string match.
- Indexing pushes vectors to Qdrant for unchanged files whose embeddings were
  regenerated (for example after an embedding format change).

### Fixed

- Indexing failed with "Unable to create local embeddings" when a symbol was
  larger than the embedding model's 2048-token context (for example a long React
  component). Symbols are now split into consecutive line windows of at most
  3,000 characters, each keeping its symbol name and exact line range; embedded
  text is capped at 4,000 characters as a last-resort guard. The Ollama error
  message is now included in indexing failures.
- Expression-bodied arrow functions (`const f = () => <div/>`) no longer create
  a chunk that runs to the end of the file.
- Java indexing failed on Java 21 source (records, pattern `switch`) and
  aborted the whole indexing job. Upgraded JavaParser from 3.25.4 to 3.28.2 (the
  first release with Java 21 syntax) and parse with `BLEEDING_EDGE`. A file with
  syntax errors now fails with the parser's messages instead of silently
  producing no chunks.
- Test contexts use a unique in-memory H2 database, so cached Spring contexts
  no longer reset each other's ID sequences and cause primary-key collisions.

Existing indexed repositories must be re-indexed to pick up the new embedding
format. Until then, query vectors use the new prefix while stored vectors do
not match it.

## 2026-10-09

### Fixed

- Fixed failing backend tests that asserted on indexing and reranked-search
  results before the background job had finished. Added `IndexingTestSupport`
  to wait for indexing and search jobs, updated reranked assertions to read the
  completed job result, and made the live Qdrant test classes skip when Qdrant
  is unreachable. `mvn test` passes with 28 tests.

## 2026-10-08

### Added

- Add configurable ask-context character budgeting, duplicate-chunk removal,
  whole-chunk selection, and citations numbered only for selected context.
- Return an explicit insufficient-evidence result without an Ollama call when
  no chunks fit, and label generated citation references outside the selected
  source set as unverified. Expose the evidence state in the frontend.
- Record the indexed Git HEAD for Git repositories, with a database migration
  and bounded `git rev-parse` invocation. Content hashes remain authoritative
  for dirty working trees.
- Reconcile changed and deleted file vectors by Qdrant point ID, upserting
  only vectors for changed/new files instead of recreating the collection.
  Rebuild vectors from PostgreSQL if the collection is missing.

- Added SHA-256 source file hashes and a repository index version. Re-indexing
  reuses unchanged file/chunk/embedding records, reconciles changed and deleted
  paths, and commits hashes/version after successful indexing.

### Changed

- Index requests scan completed repositories to detect source changes instead
  of immediately skipping them; unchanged file records and vectors are reused.

## 2026-10-07

### Changed

- Index job failures now remain visible if status persistence fails, executor
  rejection is recorded as a failed job, and embedding/Qdrant failures include
  concise file-level details. Qdrant connection errors are no longer treated
  as a missing collection, and interrupted calls preserve the thread signal.
- Split parser output from chunk persistence. Index jobs now persist a distinct
  CHUNKING stage between PARSING and EMBEDDING.
- Re-index retries and forced re-indexes now clear previous file, chunk, and
  embedding metadata and rebuild the repository's Qdrant collection after a
  successful scan, removing duplicate and stale records/points.
- Qdrant batch storage failures now fail the indexing job instead of silently
  allowing it to report completion.
- Created indexing jobs before repository scanning and persist the SCANNING
  stage, discovered file metadata, and candidate count as the job progresses.
- Defer clearing prior metadata during forced re-indexing until scanning
  succeeds, so a scan failure does not erase the current index.

## 2026-10-04

### Changed

- Persisted indexing job stages for queued work, scanning, parsing, embedding,
  vector storage, completion, and failure.
- Parser failures now include file paths and useful reasons in the failed job
  message, while parsing continues across other files.
- Added Flyway migration V3 for the durable indexing stage field.
- Normalized code-search text consistently for BM25 and deterministic
  reranking, including case-insensitive matching and camelCase/PascalCase
  boundaries (for example, `validateToken` matches `validate token`).
- Disabled SHA-256 placeholder embeddings by default, made embedding failures
  fail indexing clearly, and surfaced unavailable vector retrieval in search
  responses while preserving hybrid BM25 candidates.
- Persisted an embedding model key and refresh existing vectors during
  re-indexing when the configured model differs or legacy provenance is absent.
- Added Flyway migration V4 for embedding model provenance.
- Extended retrieval benchmark reports with Precision@K and mean query latency
  alongside Recall@K and MRR.
- Added a standalone 15-query labelled retrieval dataset and Python runner for
  comparing keyword, vector, hybrid, and reranked search against this codebase.

## 2026-10-02

### Documentation

- Refined the GitHub README with badges, navigation, accurate local-model
  setup, and the current backend/frontend status.
- Synchronized project memory with the actual backend/frontend state and
  documented the remaining frontend, PostgreSQL, indexing, reliability, and
  verification work.
- Recorded the H2 development-store, Ollama, reranking, parser, and
  provenance decisions in `DECISIONS.md`.
- Replaced the minimal root README with a GitHub-facing project overview,
  setup guide, API examples, architecture summary, and roadmap.

### Added

- Added semantic declaration chunking for TypeScript and JavaScript classes,
  interfaces, types, functions, arrow functions, and methods.
- Added indentation-aware Python class and function chunking.
- Added parser tests covering JavaScript/TypeScript and Python source files.

## 2026-10-02

### Added

- Added local Ollama-backed `POST /api/ask` generation with retrieved context
  and numbered source citations.
- Added `.env.example` documenting local-only configuration without API keys.
- `/api/ask` returns HTTP 503 when the configured local chat model is
  unavailable instead of exposing an internal error.
- Added live Qdrant integration coverage for indexing and vector retrieval.
- Added an explainable local reranking baseline over hybrid candidates.
- Added `POST /api/search/reranked`, preserving retrieval and reranking scores
  plus keyword/vector provenance flags.
- Added unit coverage for exact identifier promotion during reranking.
- Added an offline benchmark harness for comparing retrieval strategies with
  mean Recall@K and reciprocal rank.
- Added a live benchmark integration test covering keyword, vector, hybrid,
  and reranked retrieval against labelled fixture chunks.

### Design

- Reranking uses bounded token overlap, exact phrase, identifier, and RRF
  signals. It requires no hosted API or model download and leaves a seam for a
  local cross-encoder later.

### Fixed

- Qdrant points now use code chunk IDs, allowing correct BM25/vector joins.
- Vector payloads now include chunk content for complete search results.
- Qdrant collection names now derive from the repository path, preventing stale
  vectors from colliding when database-generated repository IDs are reused.
- Qdrant upserts now select only embeddings belonging to the indexed repository,
  preventing cross-repository search results.

## 2026-10-01

### Added

- Added repository-scoped Apache Lucene BM25 keyword search over persisted code chunks.
- Added `POST /api/search/keyword` with chunk provenance, line ranges, and BM25 scores.
- Added integration tests for exact code identifier retrieval and invalid requests.
- Added reciprocal-rank-fusion hybrid search at `POST /api/search/hybrid`.
- Added unit and integration coverage for hybrid retrieval with Qdrant disabled.
- Added offline Recall@K and reciprocal-rank metrics for ranked chunk IDs.

### Verified

- Full backend Maven test suite passes with 11 tests.
- Keyword retrieval works with Qdrant disabled because it uses the local Lucene index.
- Hybrid retrieval falls back to its BM25 candidates when Qdrant is unavailable.
- Retrieval metrics tests pass for hits, misses, and invalid configuration.

### Fixed

- Changed embedding JSON persistence to `@Lob`; 768-dimensional vectors no longer overflow the 10 KB H2 column.

### Verified

- `mvn clean test` passes all 9 backend tests.
- Live Qdrant verification remains pending because Docker/gRPC networking is unavailable in the current environment.

## 2026-08-25

### Added

- Java 21-compatible Maven Surefire configuration for Mockito agent attachment
- A stronger repository ignore filter for nested generated directories and local virtualenv paths
- A regression test covering nested target and .venv paths in the scanner

### Changed

- Updated the project state and architecture docs to reflect verified Phase 1 ingestion work
- Moved the backend configuration to the actual Java 21 environment instead of the previously mismatched Java 25 setup

### Fixed

- Resolved the Java version mismatch that blocked Maven tests under the current environment
- Fixed the failing temp-directory setup for Surefire by pointing it to a valid project build directory
- Restored the backend tests to a clean BUILD SUCCESS state

## 2026-08-16

### Added

- Project foundation restart based on the master prompt requirements
- Local toolchain verification for Java 21, Maven, and Node.js
- Initial project-state metadata files
- Spring Boot health endpoint and backend skeleton
- Repository ingestion controller, request/response DTOs, and scanner skeleton
- Frontend app shell scaffold
- Local infrastructure compose file for PostgreSQL, Qdrant, and Ollama

### Changed

- Project state advanced from empty bootstrapping into Phase 0 completion and Phase 1 ingestion work

### Fixed

- Reconstructed the project state from the actual repository instead of assuming previous session memory
- Added the missing validation starter dependency required for request validation in the ingestion API
## 2026-10-03

### Added

- Added PostgreSQL runtime configuration, Flyway metadata schema migration,
  and an H2-only test configuration.
- Added a path-safe repository source endpoint and citation source viewer with
  highlighted line ranges.
- Implemented the Next.js repository indexing, search, and local ask workflow.
- Added semantic, keyword/BM25, hybrid, and reranked search mode selection.
- Added provenance-aware result cards, code previews, answer citations, and
  local API error states.
- Added a Next.js development rewrite from `/api/*` to Spring Boot on port
  8080.

### Verified

- `npm run build` completed successfully in `frontend`.
- Source endpoint tests cover highlighted ranges and path traversal rejection.
- `mvn clean compile` and the focused H2-backed controller test pass.
- Live PostgreSQL migration verification remains pending because Docker is not
  reachable in the current sandbox.
