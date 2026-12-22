import { useEffect, useState, type FormEvent } from 'react'
import {
  createSource,
  fetchFromSource,
  fetchSourceHealth,
  fetchUsers,
  formatDateTime,
  isUnfinished,
  setSourceOwner,
  setSourceStatus,
  SOURCE_TYPES,
  type SourceHealth,
  type UserAdmin,
} from './api'
import { FreshnessBadge } from './FreshnessBadge'
import { LoadError } from './LoadError'

/** How current each source's prices are, and a switch to pause imports from it. */
export function SourcesView() {
  const [sources, setSources] = useState<SourceHealth[] | null>(null)
  const [partners, setPartners] = useState<UserAdmin[]>([])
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

  useEffect(() => {
    const controller = new AbortController()
    // A failed load only leaves the partner choice empty.
    fetchUsers({ role: 'PARTNER', page: 0 }, controller.signal)
      .then((page) => setPartners(page.content))
      .catch(() => setPartners([]))
    return () => controller.abort()
  }, [])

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
      {error && <LoadError message={error} canRetry={sources === null} />}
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
              <th>Partner</th>
              <th>Imports</th>
            </tr>
          </thead>
          <tbody>
            {sources.map((s) => (
              <tr key={s.id}>
                <td>
                  {s.name}{' '}
                  {s.synthetic && <span className="badge">synthetic</span>}
                </td>
                <td className="num">{s.listings}</td>
                <td className="num">{s.fresh}</td>
                <td className="num">{s.aging}</td>
                <td className="num">{s.stale}</td>
                <td>
                  {s.lastObservedAt && s.freshness ? (
                    <>
                      {formatDateTime(s.lastObservedAt)}{' '}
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
                  {s.fetchable ? (
                    '—'
                  ) : (
                    <select
                      aria-label={`Partner of ${s.name}`}
                      value={s.ownerId ?? ''}
                      disabled={busyId !== null}
                      onChange={(e) => run(s, () => setSourceOwner(s.id, e.target.value ? Number(e.target.value) : null))}
                    >
                      <option value="">none</option>
                      {s.ownerId !== null && !partners.some((p) => p.id === s.ownerId) && (
                        <option value={s.ownerId}>{s.ownerEmail}</option>
                      )}
                      {partners.map((p) => (
                        <option key={p.id} value={p.id}>
                          {p.displayName}
                        </option>
                      ))}
                    </select>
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
      <AddSource onAdded={() => setVersion((v) => v + 1)} />
    </main>
  )
}

function AddSource({ onAdded }: { onAdded: () => void }) {
  const [name, setName] = useState('')
  const [type, setType] = useState<string>(SOURCE_TYPES[0])
  const [terms, setTerms] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await createSource(name, type, terms)
      setName('')
      setTerms('')
      onAdded()
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <h3>Add a source</h3>
      <form className="filters" onSubmit={submit}>
        <input aria-label="Source name" placeholder="Name" required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} />
        <select aria-label="Source type" value={type} onChange={(e) => setType(e.target.value)}>
          {SOURCE_TYPES.map((t) => (
            <option key={t} value={t}>
              {t === 'MOCK' ? 'synthetic demo data' : t.replace(/_/g, ' ').toLowerCase()}
            </option>
          ))}
        </select>
        <input aria-label="Terms" placeholder="Where its terms allow this use" maxLength={500} value={terms} onChange={(e) => setTerms(e.target.value)} />
        <button type="submit" disabled={busy}>
          Add
        </button>
      </form>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </>
  )
}
