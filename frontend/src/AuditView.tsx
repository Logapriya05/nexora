import { useEffect, useState } from 'react'
import { fetchAuditEvents, formatDateTime, type AuditEvent, type Page } from './api'
import { LoadError } from './LoadError'

const ACTIONS = [
  'MATCH_APPROVED',
  'MATCH_REJECTED',
  'MATCH_REASSIGNED',
  'PRODUCT_CREATED',
  'CATEGORY_CREATED',
  'CATEGORY_RENAMED',
  'SOURCE_CREATED',
  'SOURCE_PAUSED',
  'SOURCE_RESUMED',
  'SOURCE_OWNER_CHANGED',
  'IMPORT_STARTED',
  'IMPORT_RETRIED',
  'IMPORT_CANCELLED',
  'USER_ROLES_CHANGED',
  'USER_DISABLED',
  'USER_ENABLED',
]
const label = (value: string) => value.replace(/_/g, ' ').toLowerCase()

/** Who did what in the admin area, newest first. Read-only. */
export function AuditView() {
  const [action, setAction] = useState('')
  const [page, setPage] = useState(0)
  const [events, setEvents] = useState<Page<AuditEvent> | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchAuditEvents(action, page, controller.signal)
      .then((data) => {
        setEvents(data)
        setError(null)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [action, page])

  return (
    <main className="results">
      <div className="filters">
        <select
          aria-label="Action"
          value={action}
          onChange={(e) => {
            setAction(e.target.value)
            setPage(0)
          }}
        >
          <option value="">All actions</option>
          {ACTIONS.map((a) => (
            <option key={a} value={a}>
              {label(a)}
            </option>
          ))}
        </select>
      </div>
      {error && <LoadError message={error} />}
      {!events && !error && <p className="status">Loading…</p>}
      {events && events.content.length === 0 && <p className="status">No actions recorded yet.</p>}
      {events && events.content.length > 0 && (
        <>
          <table className="plain">
            <thead>
              <tr>
                <th>When</th>
                <th>Who</th>
                <th>Action</th>
                <th>On</th>
                <th>Details</th>
              </tr>
            </thead>
            <tbody>
              {events.content.map((e) => (
                <tr key={e.id}>
                  <td>{formatDateTime(e.createdAt)}</td>
                  <td>{e.actorEmail}</td>
                  <td>{label(e.action)}</td>
                  <td>
                    {label(e.entityType)} #{e.entityId}
                  </td>
                  <td className="muted">
                    {Object.entries(e.metadata)
                      .filter(([key]) => key !== 'sha256')
                      .map(([key, value]) => (
                        <div key={key}>
                          {key}: {String(value)}
                        </div>
                      ))}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          <div className="pager">
            <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>
              Previous
            </button>
            <span>
              Page {events.page + 1} of {events.totalPages} ({events.totalElements} actions)
            </span>
            <button type="button" disabled={page + 1 >= events.totalPages} onClick={() => setPage(page + 1)}>
              Next
            </button>
          </div>
        </>
      )}
    </main>
  )
}
