import { useEffect, useState, type FormEvent } from 'react'
import {
  cancelJob,
  fetchImportSources,
  fetchJobErrors,
  fetchJobs,
  formatDateTime,
  isUnfinished,
  retryJob,
  uploadCsv,
  type ImportArea,
  type IngestionError,
  type IngestionJob,
  type Source,
} from './api'

type Errors = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; rows: IngestionError[] }

/** Upload a CSV into a source, then see the job's counts and every rejected row. */
export function ImportView({ area }: { area: ImportArea }) {
  const [sources, setSources] = useState<Pick<Source, 'id' | 'name'>[]>([])
  const [sourceId, setSourceId] = useState('')
  const [file, setFile] = useState<File | null>(null)
  const [uploading, setUploading] = useState(false)
  const [uploadError, setUploadError] = useState<string | null>(null)
  const [jobs, setJobs] = useState<IngestionJob[]>([])
  const [jobsVersion, setJobsVersion] = useState(0)
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const selected = jobs.find((j) => j.id === selectedId) ?? null

  useEffect(() => {
    const controller = new AbortController()
    fetchImportSources(area, controller.signal)
      .then((list) => {
        const active = list.filter((s) => s.status === 'ACTIVE')
        setSources(active)
        // Prefer the CSV demo source; any active source can receive a CSV.
        const preferred = active.find((s) => /csv/i.test(s.name)) ?? active[0]
        setSourceId((current) => current || (preferred ? String(preferred.id) : ''))
      })
      .catch(() => setSources([]))
    return () => controller.abort()
  }, [area])

  useEffect(() => {
    const controller = new AbortController()
    fetchJobs(area, controller.signal)
      .then((page) => setJobs(page.content))
      .catch(() => {}) // keep the last known state; the next change or poll tries again
    return () => controller.abort()
  }, [area, jobsVersion])

  // Imports run in the background, so ask again while one is unfinished.
  const waiting = jobs.some(isUnfinished)
  useEffect(() => {
    if (!waiting) return
    const timer = setInterval(() => setJobsVersion((v) => v + 1), 1500)
    return () => clearInterval(timer)
  }, [waiting])

  function show(job: IngestionJob) {
    setJobs((current) => [job, ...current.filter((j) => j.id !== job.id)])
    setSelectedId(job.id)
    setJobsVersion((v) => v + 1)
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!file || !sourceId) return
    setUploading(true)
    setUploadError(null)
    try {
      show(await uploadCsv(area, Number(sourceId), file))
    } catch (err) {
      setUploadError((err as Error).message)
    } finally {
      setUploading(false)
    }
  }

  return (
    <main className="layout">
      <section className="results">
        <form className="filters" onSubmit={submit}>
          <select aria-label="Source" value={sourceId} onChange={(e) => setSourceId(e.target.value)}>
            {sources.length === 0 && <option value="">{area === 'admin' ? 'No active sources' : 'No source assigned yet; ask an administrator'}</option>}
            {sources.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
              </option>
            ))}
          </select>
          <input aria-label="CSV file" type="file" accept=".csv,text/csv" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          <button type="submit" disabled={!file || !sourceId || uploading}>
            {uploading ? 'Uploading…' : 'Import'}
          </button>
        </form>
        <p className="muted">
          Columns and rules: docs/csv-format.md. A sample file is in samples/demo-prices.csv. Re-importing the same file
          is safe: rows already stored are counted as duplicates.
        </p>
        {uploadError && (
          <p className="status error" role="alert">
            {uploadError}
          </p>
        )}

        <h3>Recent imports</h3>
        {jobs.length === 0 ? (
          <p className="status">No imports yet.</p>
        ) : (
          <table>
            <thead>
              <tr>
                <th>Job</th>
                <th>Status</th>
                <th className="num">Rows</th>
                <th className="num">Failed</th>
                <th>Started</th>
              </tr>
            </thead>
            <tbody>
              {jobs.map((j) => (
                <tr key={j.id} className={j.id === selected?.id ? 'selected' : undefined} onClick={() => setSelectedId(j.id)}>
                  <td>
                    #{j.id} <span className="muted">{j.fileName ?? ''}</span>
                  </td>
                  <td>
                    <span className={`job job-${j.status.toLowerCase()}`}>{j.status.replace(/_/g, ' ').toLowerCase()}</span>
                  </td>
                  <td className="num">{j.recordsSeen}</td>
                  <td className="num">{j.recordsFailed}</td>
                  <td>{formatDateTime(j.startedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
      <aside className="detail">
        {selected === null ? (
          <p className="status">Import a file or select a job to see its result.</p>
        ) : (
          <JobDetail
            key={`${selected.id}-${selected.status}`}
            area={area}
            job={selected}
            onChanged={show}
          />
        )}
      </aside>
    </main>
  )
}

function JobDetail({ area, job, onChanged }: { area: ImportArea; job: IngestionJob; onChanged: (job: IngestionJob) => void }) {
  const [busy, setBusy] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)
  const [errors, setErrors] = useState<Errors>({ state: 'loading' })

  useEffect(() => {
    const controller = new AbortController()
    fetchJobErrors(area, job.id, controller.signal)
      .then((page) => setErrors({ state: 'ready', rows: page.content }))
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setErrors({ state: 'error', message: e.message })
      })
    return () => controller.abort()
  }, [area, job.id])

  async function run(action: (jobId: number) => Promise<IngestionJob>) {
    setBusy(true)
    setActionError(null)
    try {
      onChanged(await action(job.id))
    } catch (e) {
      setActionError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <div>
      <h2>Import #{job.id}</h2>
      <p className="muted">
        {job.fileName} · {job.status.replace(/_/g, ' ').toLowerCase()}
        {job.retryOfJobId !== null && ` · attempt ${job.attempt}, retry of #${job.retryOfJobId}`}
      </p>
      {isUnfinished(job) && (
        <p className="status" role="status">
          {job.status === 'PENDING' ? 'Waiting for the import worker…' : 'Importing…'}
        </p>
      )}
      {job.status === 'PENDING' && area === 'admin' && (
        <p>
          <button type="button" className="secondary" disabled={busy} onClick={() => run(cancelJob)}>
            Cancel this import
          </button>
        </p>
      )}
      {job.failureReason && <p className="status error">{job.failureReason}</p>}
      {job.retryable && area === 'partner' && (
        <p className="status">Some rows failed for a temporary reason. Upload the file again; saved prices are not duplicated.</p>
      )}
      {job.retryable && area === 'admin' && (
        <p>
          <button type="button" disabled={busy} onClick={() => run(retryJob)}>
            {busy ? 'Retrying…' : 'Retry this import'}
          </button>{' '}
          <span className="muted">{job.kind === 'FETCH' ? 'Reads the source again.' : 'Runs the stored file again.'} Prices already saved are not duplicated.</span>
        </p>
      )}
      {actionError && (
        <p className="error" role="alert">
          {actionError}
        </p>
      )}
      <dl className="attributes">
        {(
          [
            ['Rows read', job.recordsSeen],
            ['Succeeded', job.recordsSucceeded],
            ['Failed', job.recordsFailed],
            ['Duplicates', job.recordsDuplicate],
            ['New listings', job.listingsCreated],
            ['New prices', job.observationsCreated],
          ] as const
        ).map(([k, v]) => (
          <div key={k}>
            <dt>{k}</dt>
            <dd>{v}</dd>
          </div>
        ))}
      </dl>
      <h3>Rejected rows</h3>
      {errors.state === 'loading' && <p className="status">Loading errors…</p>}
      {errors.state === 'error' && <p className="status error">{errors.message}</p>}
      {errors.state === 'ready' && errors.rows.length === 0 && <p className="status">None.</p>}
      {errors.state === 'ready' && errors.rows.length > 0 && (
        <table>
          <thead>
            <tr>
              <th className="num">Line</th>
              <th>Record</th>
              <th>Problem</th>
            </tr>
          </thead>
          <tbody>
            {errors.rows.map((e, i) => (
              <tr key={`${e.rowNumber}-${i}`}>
                <td className="num">{e.rowNumber}</td>
                <td>{e.sourceRecordKey ?? '—'}</td>
                <td>
                  <strong>{e.errorCode}</strong>
                  <div className="muted">
                    {e.message}
                    {e.attemptCount > 1 && ` (tried ${e.attemptCount} times)`}
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  )
}
