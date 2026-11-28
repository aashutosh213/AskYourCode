# Local Stack Verification — 2026-11-28

End-to-end check of the normal local stack (TODO "Verify the normal local stack
end to end"). Commit under test: `746cc0f` plus the Qdrant recovery fix below.

## Environment

- Fedora Linux, Java 21.0.12 (Temurin), Maven, Node 24.19, Podman 5.8.4 (rootless).
- Docker Desktop's daemon was not running, so the compose services were started
  with Podman using the same names, images, ports, and volumes as
  `infrastructure/docker-compose.yml`:

  ```bash
  podman run -d --name askyourcode-postgres -e POSTGRES_DB=askyourcode -e POSTGRES_USER=askyourcode -e POSTGRES_PASSWORD=askyourcode -p 5432:5432 -v postgres_data:/var/lib/postgresql/data docker.io/library/postgres:16-alpine
  podman run -d --name askyourcode-qdrant -p 6333:6333 -p 6334:6334 -v qdrant_data:/qdrant/storage docker.io/qdrant/qdrant:v1.10.1
  podman run -d --name askyourcode-ollama -p 11434:11434 -v ollama_data:/root/.ollama docker.io/ollama/ollama:latest
  podman exec askyourcode-ollama ollama pull nomic-embed-text
  podman exec askyourcode-ollama ollama pull qwen2.5-coder:0.5b
  ```

- Ollama ran on CPU (no GPU passthrough to the container).

## Results

| Area | Command / action | Outcome |
|---|---|---|
| Backend tests | `cd backend && mvn test` | 66 passed, 0 skipped (live Qdrant and Ollama tests ran, not skipped) |
| PostgreSQL + Flyway | `mvn spring-boot:run` on an empty database | V1–V7 applied, schema at v7, app started |
| Full index | index `/mnt/storage/Projects/AskYourCode` | COMPLETED in 160 s, CPU Ollama: 102 files, 520 chunks, 520 embeddings, 520 Qdrant points, Git HEAD recorded |
| Unchanged re-index | same request again | 3 s; 520 embeddings skipped; index version unchanged |
| One-file change | append a line to one file, re-index | 2 embeddings regenerated, 2 points pushed, 518 skipped; version +1 |
| Collection lost, no file changes | delete collection, re-index | collection recreated with all 520 points |
| Collection lost **and** a file changed | delete collection, edit a file, re-index | **Bug (fixed):** only 2 of 520 points restored, and later re-indexes never repaired it. After fix: 527/527 (count includes new test code) |
| Search | keyword / vector / hybrid / reranked, "how are repository paths validated against symlink escapes" | All four put `validation/RepositoryPaths.java` first; latency 401 / 70 / 194 ms (keyword includes a Lucene index rebuild) |
| Ask, relevant question | "How does RepositoryPaths prevent symlink escapes?" | Answer in 7 s with 5 valid citations to `RepositoryPaths.java` and its test. The 0.5b model's explanation is partly wrong |
| Ask, nonsense question | "zzqx flibbertigibbet wombat" | **Application gap:** `insufficientEvidence=false`; vector search returned the 5 nearest unrelated chunks and the model produced filler |
| Frontend | `cd frontend && npm ci && npm run build` | Registry reachable (the earlier 403 no longer happens); build succeeds. `npm audit`: 4 vulnerabilities (1 moderate, 2 high, 1 critical), not addressed |

## Environment issues (not application defects)

- `curl http://localhost:6333` resets: rootless Podman's port forwarder does
  not accept the IPv6 loopback (`::1`) for Qdrant. `127.0.0.1` works, and Java
  resolves `localhost` to IPv4 first, so the backend is unaffected.
- Qdrant's Java client logs `ERROR ... Get collection info operation failed:
  NOT_FOUND` the first time a repository is indexed. The app then creates the
  collection; the ERROR line is expected noise.
- The Qdrant test classes leave their temporary repositories' collections in
  Qdrant after a run.

## Application findings

1. **Fixed — incomplete Qdrant recovery.** `RepositoryIndexingService` only
   repopulated a missing collection when no files changed; otherwise it pushed
   only the changed files' vectors into the newly created collection. It now
   checks for the collection first and pushes every stored vector when it is
   missing. Regression test: `LiveQdrantRecoveryIntegrationTest` (fails 2 vs 4
   points without the fix; needs live Qdrant and Ollama with
   `nomic-embed-text`, otherwise it skips).
2. **Open — a collection that exists but is incomplete is never repaired.**
   A normal re-index pushes only changed files, so points lost while the
   collection still exists stay missing until `force=true`.
3. **Open — no relevance floor for insufficient evidence.** Vector search always
   returns its nearest neighbours, so `/api/ask` treats unrelated chunks as
   evidence. A minimum vector similarity (or requiring a keyword hit) is needed
   before the insufficient-evidence path can trigger for off-topic questions.

## Not covered

- The labelled retrieval benchmark and citation-correctness evaluation
  (separate TODO item).
- Frontend behaviour in a browser; only the production build was checked.
