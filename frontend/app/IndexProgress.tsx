'use client';

import { useEffect, useState } from 'react';

export type IndexJobStatus = 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED';
export type IndexStage = 'QUEUED' | 'SCANNING' | 'PARSING' | 'CHUNKING' | 'EMBEDDING' | 'STORING' | 'COMPLETED' | 'FAILED';
export type RepositoryFile = { relativePath: string; fileName: string; language: string; sizeBytes: number };

/** Mirrors the backend RepositoryIndexJob record returned by GET /api/repositories/index/{jobId}. */
export type IndexJob = {
  jobId: string;
  repositoryPath: string;
  status: IndexJobStatus;
  stage: IndexStage | string | null;
  filesDiscovered: number;
  files: RepositoryFile[] | null;
  startedAt: string | null;
  completedAt: string | null;
  message: string | null;
};

/** Client-side view of an indexing run, including polling problems the backend never sees. */
export type IndexProgressState = {
  job: IndexJob;
  /** Last pipeline stage the job was seen in before it failed, so the failure can be placed. */
  lastActiveStage: string | null;
  /** Set when polling itself fails (network, 404, backend restart), separate from a FAILED job. */
  pollError: string | null;
  /** Consecutive poll failures; polling stops after a few. */
  pollFailures: number;
};

const pipeline: { stage: IndexStage; label: string }[] = [
  { stage: 'QUEUED', label: 'Queued' },
  { stage: 'SCANNING', label: 'Scan' },
  { stage: 'PARSING', label: 'Parse' },
  { stage: 'CHUNKING', label: 'Chunk' },
  { stage: 'EMBEDDING', label: 'Embed' },
  { stage: 'STORING', label: 'Store' },
  { stage: 'COMPLETED', label: 'Done' },
];

export function isActive(status: string | undefined): boolean {
  return status === 'QUEUED' || status === 'RUNNING';
}

function stageIndex(stage: string | null | undefined): number {
  return pipeline.findIndex(step => step.stage === stage);
}

function formatDuration(milliseconds: number): string {
  const seconds = Math.max(0, Math.floor(milliseconds / 1000));
  if (seconds < 60) return `${seconds}s`;
  const minutes = Math.floor(seconds / 60);
  return `${minutes}m ${String(seconds % 60).padStart(2, '0')}s`;
}

function useNow(enabled: boolean): number {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!enabled) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [enabled]);
  return now;
}

export function IndexProgress({ progress }: { progress: IndexProgressState }) {
  const { job, lastActiveStage, pollError } = progress;
  const active = isActive(job.status);
  const failed = job.status === 'FAILED';
  const completed = job.status === 'COMPLETED';
  const now = useNow(active && !pollError);

  // On failure the backend reports stage FAILED; highlight where it stopped instead.
  const currentIndex = failed ? stageIndex(lastActiveStage) : stageIndex(job.stage);
  const startedAt = job.startedAt ? Date.parse(job.startedAt) : NaN;
  const endedAt = job.completedAt ? Date.parse(job.completedAt) : now;
  const elapsed = Number.isFinite(startedAt) ? formatDuration(endedAt - startedAt) : null;

  const tone = failed ? 'border-rose-900/70 bg-rose-950/30' : completed ? 'border-emerald-900/70 bg-emerald-950/20' : 'border-sky-900/70 bg-sky-950/30';
  const statusText = failed ? 'Indexing failed' : completed ? 'Indexing complete' : job.status === 'QUEUED' ? 'Waiting to start' : 'Indexing in progress';
  const statusColor = failed ? 'text-rose-200' : completed ? 'text-emerald-200' : 'text-sky-200';

  return (
    <div className={`mt-5 rounded-xl border p-4 text-sm ${tone}`} aria-live="polite" role="status">
      <div className="flex items-center justify-between gap-3">
        <span className={`flex items-center gap-2 font-medium ${statusColor}`}>
          {active && <span className="h-2 w-2 animate-pulse rounded-full bg-sky-400" aria-hidden="true" />}
          {statusText}
        </span>
        <span className="text-xs text-slate-400">{elapsed && (active ? `${elapsed} elapsed` : `took ${elapsed}`)}</span>
      </div>

      <ol className="mt-4 grid grid-cols-7 gap-1" aria-label="Indexing stages">
        {pipeline.map((step, index) => {
          const done = completed || (currentIndex >= 0 && index < currentIndex);
          const current = !completed && index === currentIndex;
          const bar = current && failed ? 'bg-rose-500' : current ? 'bg-sky-400 animate-pulse' : done ? 'bg-emerald-500/80' : 'bg-slate-700';
          const label = current && failed ? 'text-rose-300' : current ? 'text-sky-200' : done ? 'text-slate-300' : 'text-slate-600';
          return (
            <li key={step.stage} className="min-w-0" aria-current={current ? 'step' : undefined}>
              <div className={`h-1.5 rounded-full ${bar}`} />
              <p className={`mt-1.5 truncate text-[10px] font-medium uppercase tracking-wide ${label}`}>{step.label}</p>
            </li>
          );
        })}
      </ol>

      <dl className="mt-4 grid grid-cols-2 gap-3 text-xs">
        <div>
          <dt className="text-slate-500">Stage</dt>
          <dd className="mt-0.5 font-medium text-slate-200">{failed && lastActiveStage ? `Failed during ${lastActiveStage.toLowerCase()}` : (job.stage ?? job.status).toLowerCase()}</dd>
        </div>
        <div>
          <dt className="text-slate-500">Files discovered</dt>
          <dd className="mt-0.5 font-medium text-slate-200">{job.filesDiscovered > 0 || stageIndex(job.stage) > stageIndex('SCANNING') || !active ? job.filesDiscovered : 'scanning…'}</dd>
        </div>
      </dl>

      {job.message && <p className={`mt-3 leading-5 ${failed ? 'whitespace-pre-wrap break-words text-rose-200' : 'text-slate-300'}`}>{job.message}</p>}
      {pollError && <p className="mt-3 rounded-lg border border-amber-900/70 bg-amber-950/30 p-2 text-xs leading-5 text-amber-200">{pollError}</p>}
      {active && !pollError && <p className="mt-3 text-xs text-slate-500">You can keep searching while this runs. Results may be incomplete until indexing completes.</p>}
      <p className="mt-2 break-all text-[11px] text-slate-600">Job {job.jobId}</p>
    </div>
  );
}
