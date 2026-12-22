import { useEffect, useState, type FormEvent } from 'react'
import {
  deleteAlert,
  fetchAlerts,
  fetchDeliveries,
  formatDateTime,
  formatMoney,
  markDeliveriesRead,
  updateAlert,
  type AlertDelivery,
  type Page,
  type PriceAlert,
} from './api'
import { LoadError } from './LoadError'

function describe(a: PriceAlert): string {
  const target = formatMoney(a.targetPrice, a.currency)
  return a.conditionType === 'PRICE_BELOW'
    ? `at or below ${target}`
    : `${a.threshold}% below ${formatMoney(a.baselinePrice, a.currency)}, so ${target} or less`
}

function statusOf(a: PriceAlert): string {
  if (!a.active) return 'paused'
  return a.triggered ? 'price reached' : 'watching'
}

/** The user's notifications and the alerts that produce them. */
export function AlertsView({ onChanged }: { onChanged: () => void }) {
  const [alerts, setAlerts] = useState<PriceAlert[] | null>(null)
  const [deliveries, setDeliveries] = useState<Page<AlertDelivery> | null>(null)
  const [page, setPage] = useState(0)
  const [version, setVersion] = useState(0)
  const [editing, setEditing] = useState<{ id: number; threshold: string } | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([fetchAlerts(controller.signal), fetchDeliveries(page, controller.signal)])
      .then(([a, d]) => {
        setAlerts(a)
        setDeliveries(d)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [page, version])

  async function run(change: () => Promise<unknown>) {
    setBusy(true)
    setError(null)
    try {
      await change()
      setEditing(null)
      setVersion((v) => v + 1)
      onChanged()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  function remove(alert: PriceAlert) {
    // Deleting an alert deletes its notifications, which can leave a later page empty.
    return run(async () => {
      await deleteAlert(alert.id)
      setPage(0)
    })
  }

  function saveThreshold(e: FormEvent) {
    e.preventDefault()
    if (editing) run(() => updateAlert(editing.id, { threshold: Number(editing.threshold) }))
  }

  const newest = deliveries?.content[0]
  return (
    <main className="alerts">
      {error && <LoadError message={error} canRetry={alerts === null} />}
      {(!alerts || !deliveries) && !error && <p className="status">Loading…</p>}

      {deliveries && (
        <section className="results">
          <div className="row-between">
            <h2>Notifications</h2>
            {newest && deliveries.content.some((d) => !d.read) && (
              <button
                type="button"
                className="secondary"
                disabled={busy}
                onClick={() => run(() => markDeliveriesRead(newest.id))}
              >
                Mark as read
              </button>
            )}
          </div>
          {deliveries.totalElements === 0 ? (
            <p className="status">Nothing yet. A notification appears here when a price reaches your target.</p>
          ) : (
            <>
              <table className="plain">
                <thead>
                  <tr>
                    <th>Product</th>
                    <th>Store</th>
                    <th className="num">Price</th>
                    <th className="num">Your target</th>
                    <th>Notified</th>
                  </tr>
                </thead>
                <tbody>
                  {deliveries.content.map((d) => (
                    <tr key={d.id} className={d.read ? undefined : 'unread'}>
                      <td>
                        <a href={`#product/${d.productId}`}>{d.productTitle}</a>{' '}
                        {!d.read && <span className="badge">new</span>}
                      </td>
                      <td>{d.storeName}</td>
                      <td className="num">{formatMoney(d.price, d.currency)}</td>
                      <td className="num">{formatMoney(d.targetPrice, d.currency)}</td>
                      <td>{formatDateTime(d.deliveredAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {deliveries.totalPages > 1 && (
                <div className="pager">
                  <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>
                    Previous
                  </button>
                  <span>
                    Page {deliveries.page + 1} of {deliveries.totalPages}
                  </span>
                  <button type="button" disabled={page + 1 >= deliveries.totalPages} onClick={() => setPage(page + 1)}>
                    Next
                  </button>
                </div>
              )}
            </>
          )}
        </section>
      )}

      {alerts && (
        <section className="results">
          <h2>Your alerts</h2>
          <p className="muted">
            An alert notifies once when the best in-stock price reaches the target, and again only after the price has
            gone back above it.
          </p>
          {alerts.length === 0 ? (
            <p className="status">No alerts yet. Open a product in the catalog to set one.</p>
          ) : (
            <table className="plain">
              <thead>
                <tr>
                  <th>Product</th>
                  <th>Notify when</th>
                  <th>Status</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {alerts.map((a) => (
                  <tr key={a.id}>
                    <td>
                      <a href={`#product/${a.productId}`}>{a.productTitle}</a>
                    </td>
                    <td>
                      {editing?.id === a.id ? (
                        <form className="alert-form" onSubmit={saveThreshold}>
                          <input
                            aria-label={a.conditionType === 'PRICE_BELOW' ? 'New target price' : 'New percent drop'}
                            type="number"
                            required
                            min="0.01"
                            max={a.conditionType === 'PERCENT_DROP' ? '99.99' : undefined}
                            step="0.01"
                            value={editing.threshold}
                            onChange={(e) => setEditing({ id: a.id, threshold: e.target.value })}
                          />
                          <button type="submit" disabled={busy}>
                            Save
                          </button>
                          <button type="button" className="secondary" onClick={() => setEditing(null)}>
                            Cancel
                          </button>
                        </form>
                      ) : (
                        describe(a)
                      )}
                    </td>
                    <td>{statusOf(a)}</td>
                    <td className="actions">
                      <button
                        type="button"
                        className="link"
                        disabled={busy}
                        onClick={() => setEditing({ id: a.id, threshold: String(a.threshold) })}
                      >
                        Change
                      </button>
                      <button
                        type="button"
                        className="link"
                        disabled={busy}
                        onClick={() => run(() => updateAlert(a.id, { active: !a.active }))}
                      >
                        {a.active ? 'Pause' : 'Resume'}
                      </button>
                      <button type="button" className="link" disabled={busy} onClick={() => remove(a)}>
                        Delete
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </section>
      )}
    </main>
  )
}
