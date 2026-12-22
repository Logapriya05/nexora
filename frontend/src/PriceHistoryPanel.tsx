import { useEffect, useState } from 'react'
import { fetchPriceHistory, formatDate, formatDateTime, formatMoney, type PriceHistory } from './api'
import { FreshnessBadge } from './FreshnessBadge'

type State = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; data: PriceHistory }

const PERIODS = [
  { days: 30, label: 'Last 30 days' },
  { days: 90, label: 'Last 90 days' },
  { days: 365, label: 'Last year' },
]

/** One listing's observations in the chosen period: summary, a small line chart and the raw points. */
export function PriceHistoryPanel({ listingId }: { listingId: number }) {
  const [view, setView] = useState<State>({ state: 'loading' })
  const [days, setDays] = useState(90)

  useEffect(() => {
    const controller = new AbortController()
    fetchPriceHistory(listingId, days, controller.signal)
      .then((data) => setView({ state: 'ready', data }))
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setView({ state: 'error', message: e.message })
      })
    return () => controller.abort()
  }, [listingId, days])

  if (view.state === 'loading') return <p className="status">Loading price history…</p>
  if (view.state === 'error')
    return (
      <p className="status error" role="alert">
        {view.message}
      </p>
    )

  const { listing, from, to, points, summary } = view.data
  const money = (v: number | null) => formatMoney(v, listing.currency)
  const change = summary.change
  return (
    <div className="history">
      <h3>Price history</h3>
      <p className="muted">
        {listing.storeName} · {listing.title}
      </p>
      <p>
        Current {money(listing.price)} <FreshnessBadge freshness={listing.freshness} />
        <span className="muted"> last observed {formatDateTime(listing.lastObservedAt)}</span>
      </p>
      <div className="filters">
        <select aria-label="Period" value={days} onChange={(e) => setDays(Number(e.target.value))}>
          {PERIODS.map((p) => (
            <option key={p.days} value={p.days}>
              {p.label}
            </option>
          ))}
        </select>
        <span className="muted">
          {formatDate(from)} to {formatDate(to)}
        </span>
      </div>
      {points.length === 0 ? (
        <p className="status">No observations in this period.</p>
      ) : (
        <>
          <dl className="attributes">
            <div>
              <dt>Lowest</dt>
              <dd>{money(summary.lowest)}</dd>
            </div>
            <div>
              <dt>Highest</dt>
              <dd>{money(summary.highest)}</dd>
            </div>
            <div>
              <dt>Change</dt>
              <dd className={change && change.amount < 0 ? 'down' : change && change.amount > 0 ? 'up' : undefined}>
                {change ? `${change.amount > 0 ? '+' : ''}${money(change.amount)}` : '—'}
                {change?.percent != null && ` (${change.percent > 0 ? '+' : ''}${change.percent}%)`}
              </dd>
            </div>
            <div>
              <dt>Price drops</dt>
              <dd>{summary.priceDrops}</dd>
            </div>
          </dl>
          {points.length > 1 && (
            <figure className="chart">
              <Sparkline points={points} />
              <figcaption className="muted row-between">
                <span>{formatDate(points[0].observedAt)}</span>
                <span>
                  {money(summary.lowest)} to {money(summary.highest)}
                </span>
                <span>{formatDate(points[points.length - 1].observedAt)}</span>
              </figcaption>
            </figure>
          )}
          <details className="assumptions">
            <summary>All {points.length} prices</summary>
          <table>
            <thead>
              <tr>
                <th>Observed</th>
                <th className="num">Price</th>
              </tr>
            </thead>
            <tbody>
              {[...points].reverse().map((p) => (
                <tr key={p.observedAt}>
                  <td>{formatDateTime(p.observedAt)}</td>
                  <td className="num">{money(p.price)}</td>
                </tr>
              ))}
            </tbody>
          </table>
          </details>
        </>
      )}
    </div>
  )
}

/** Plain SVG line; time on x, price on y. Only for shape, the table holds exact values. */
function Sparkline({ points }: { points: { observedAt: string; price: number }[] }) {
  const width = 320
  const height = 80
  const pad = 6
  const times = points.map((p) => new Date(p.observedAt).getTime())
  const prices = points.map((p) => p.price)
  const [t0, t1] = [Math.min(...times), Math.max(...times)]
  const [p0, p1] = [Math.min(...prices), Math.max(...prices)]
  const x = (t: number) => pad + ((t - t0) / (t1 - t0 || 1)) * (width - 2 * pad)
  const y = (p: number) => height - pad - ((p - p0) / (p1 - p0 || 1)) * (height - 2 * pad)
  const path = points.map((p, i) => `${i === 0 ? 'M' : 'L'}${x(times[i]).toFixed(1)},${y(p.price).toFixed(1)}`).join(' ')
  return (
    <svg className="sparkline" viewBox={`0 0 ${width} ${height}`} role="img" aria-label="Price trend">
      <path d={`${path} L${x(t1).toFixed(1)},${height} L${x(t0).toFixed(1)},${height} Z`} fill="var(--brand-soft)" />
      <path d={path} fill="none" stroke="var(--brand)" strokeWidth="2" strokeLinejoin="round" />
      {points.length <= 20 && points.map((p, i) => (
        <circle key={p.observedAt} cx={x(times[i])} cy={y(p.price)} r="3" fill="var(--brand)" />
      ))}
    </svg>
  )
}
