import { useEffect, useState } from 'react'
import { fetchFromSource, fetchSourceHealth, formatDateTime, isUnfinished, setSourceStatus, type SourceHealth } from './api'
import { FreshnessBadge } from './FreshnessBadge'

/** How current each source's prices are, and a switch to pause imports from it. */
export function SourcesView() {
  const [sources, setSources] = useState<SourceHealth[] | null>(null)
  const [version, setVersion] = useState(0)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchSourceHealth(controller.signal)
      .then(setSources)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [version])

  // A fetch runs in the background, so ask again while one is unfinished.
  const waiting = sources?.some((s) => s.lastJobStatus !== null && isUnfinished({ status: s.lastJobStatus })) ?? false
  useEffect(() => {
    if (!waiting) return
    const timer = setInterval(() => setVersion((v) => v + 1), 1500)
    return () => clearInterval(timer)
  }, [waiting])

  async function run(source: SourceHealth, action: () => Promise<unknown>) {
    setBusyId(source.id)
    setError(null)
    try {
      await action()
      setVersion((v) => v + 1)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusyId(null)
    }
  }

  return (
    <main className="results">
      <p className="muted">Fresh: seen in the last 24 hours. Aging: up to 7 days. Stale: older, so the price may have changed.
        Fetch now reads a source over the network; the result is also listed under Import CSV.</p>
      {error && (
        <p className="status error" role="alert">
          {error}
        </p>
      )}
      {!sources && !error && <p className="status">Loading…</p>}
      {sources && (
        <table className="plain">
          <thead>
            <tr>
              <th>Source</th>
              <th className="num">Listings</th>
              <th className="num">Fresh</th>
              <th className="num">Aging</th>
              <th className="num">Stale</th>
              <th>Newest price</th>
              <th>Last import</th>
              <th>Imports</th>
            </tr>
          </thead>
          <tbody>
            {sources.map((s) => (
              <tr key={s.id}>
                <td>
                  {s.name}
                  {s.synthetic && <span className="badge">synthetic</span>}
                </td>
                <td className="num">{s.listings}</td>
                <td className="num">{s.fresh}</td>
                <td className="num">{s.aging}</td>
                <td className="num">{s.stale}</td>
                <td>
                  {s.lastObservedAt && s.freshness ? (
                    <>
                      {formatDateTime(s.lastObservedAt)}
                      <FreshnessBadge freshness={s.freshness} />
                    </>
                  ) : (
                    '—'
                  )}
                </td>
                <td>
                  {s.lastJobStatus && s.lastJobStartedAt ? (
                    <>
                      <span className={`job job-${s.lastJobStatus.toLowerCase()}`}>
                        {s.lastJobStatus.replace(/_/g, ' ').toLowerCase()}
                      </span>
                      <div className="muted">
                        #{s.lastJobId}, {formatDateTime(s.lastJobStartedAt)}
                      </div>
                    </>
                  ) : (
                    '—'
                  )}
                </td>
                <td>
                  {s.status === 'DISABLED' ? (
                    'disabled'
                  ) : (
                    <div className="actions">
                    {s.fetchable && s.status === 'ACTIVE' && (
                      <button
                        type="button"
                        disabled={busyId !== null || (s.lastJobStatus !== null && isUnfinished({ status: s.lastJobStatus }))}
                        aria-label={`Fetch now from ${s.name}`}
                        onClick={() => run(s, () => fetchFromSource(s.id))}
                      >
                        Fetch now
                      </button>
                    )}
                    <button
                      type="button"
                      className={s.status === 'ACTIVE' ? 'secondary' : undefined}
                      disabled={busyId !== null}
                      aria-label={`${s.status === 'ACTIVE' ? 'Pause' : 'Resume'} ${s.name}`}
                      onClick={() => run(s, () => setSourceStatus(s.id, s.status === 'ACTIVE' ? 'PAUSED' : 'ACTIVE'))}
                    >
                      {s.status === 'ACTIVE' ? 'Pause' : 'Resume'}
                    </button>
                    </div>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </main>
  )
}
