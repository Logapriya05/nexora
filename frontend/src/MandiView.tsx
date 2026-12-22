import { useEffect, useState } from 'react'
import {
  fetchMandiHistory,
  fetchMandiMarkets,
  fetchMandiOverview,
  formatDate,
  formatDateTime,
  formatMoney,
  type MandiCommodity,
  type MandiDay,
  type MandiMarketPrice,
  type MandiOverview,
  type Page,
} from './api'
import { goTo } from './route'

const count = new Intl.NumberFormat('en-IN')
const HISTORY_DAYS = 14

/** Real wholesale prices: every product on the left, the markets of the chosen one on the right. */
export function MandiView({ chosen }: { chosen: string }) {
  const [overview, setOverview] = useState<MandiOverview | null>(null)
  const [state, setState] = useState('')
  const [query, setQuery] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchMandiOverview(state, controller.signal)
      .then((o) => {
        setOverview(o)
        setError(null)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [state])

  if (error) {
    return (
      <p className="status error" role="alert">
        {error}
      </p>
    )
  }
  if (!overview) return <p className="status">Loading mandi prices…</p>
  if (!overview.priceDate) {
    return (
      <section className="results">
        <p className="status">
          {overview.enabled
            ? 'The first prices have not arrived yet. They are read from data.gov.in; try again in a few minutes.'
            : 'This copy of NEXORA does not fetch mandi prices, because no data.gov.in key is set (NEXORA_MANDI_API_KEY).'}
        </p>
      </section>
    )
  }

  const wanted = query.trim().toLowerCase()
  const commodities = overview.commodities.filter((c) => c.name.toLowerCase().includes(wanted))
  const changes = overview.commodities.some((c) => c.previousPricePerKg !== null)
  const selected = chosen || overview.commodities[0]?.name

  return (
    <main>
      <div className="mandi-source">
        <p>
          <strong>Prices of {formatDate(overview.priceDate)}.</strong> Wholesale prices per kg at agricultural markets, not shop prices.
          {overview.lastFetch && (
            <>
              {' '}
              Read on {formatDateTime(overview.lastFetch.finishedAt)}: {count.format(overview.lastFetch.saved)} prices saved,{' '}
              {count.format(overview.lastFetch.rejected)} rejected as impossible.
            </>
          )}
        </p>
        <p>
          Source: Ministry of Agriculture and Farmers Welfare, on{' '}
          <a href="https://www.data.gov.in/resource/current-daily-price-various-commodities-various-markets-mandi" target="_blank" rel="noreferrer">
            data.gov.in
          </a>
          , under the Government Open Data License - India. Names are spelled as published.
        </p>
      </div>
      <div className="layout">
        <section className="results">
          <div className="filters">
            <input aria-label="Find a product" placeholder="Find a product" maxLength={100} value={query} onChange={(e) => setQuery(e.target.value)} />
            <select aria-label="State" value={state} onChange={(e) => setState(e.target.value)}>
              <option value="">All of India</option>
              {overview.states.map((s) => (
                <option key={s}>{s}</option>
              ))}
            </select>
          </div>
          {commodities.length === 0 ? (
            <p className="status">No product with that name.</p>
          ) : (
            <div className="mandi-list" tabIndex={0} role="region" aria-label="Products">
              <table>
                <thead>
                  <tr>
                    <th>Product</th>
                    <th className="num">Price per kg</th>
                    {changes && <th className="num wide-only">Since the day before</th>}
                    <th className="num">Markets</th>
                  </tr>
                </thead>
                <tbody>
                  {commodities.map((c) => (
                    <tr key={c.name} className={c.name === selected ? 'selected' : undefined} onClick={() => goTo('mandi', c.name)}>
                      <td>
                        <button type="button" className="link" aria-pressed={c.name === selected}>
                          {c.name}
                        </button>
                      </td>
                      <td className="num price-cell">{formatMoney(c.pricePerKg, 'INR')}</td>
                      {changes && (
                        <td className="num wide-only">
                          <Change commodity={c} />
                        </td>
                      )}
                      <td className="num">{count.format(c.markets)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
        {selected && <MandiDetail key={`${selected}/${state}`} commodity={selected} state={state} />}
      </div>
    </main>
  )
}

function Change({ commodity }: { commodity: MandiCommodity }) {
  const { pricePerKg, previousPricePerKg } = commodity
  if (previousPricePerKg === null) return <span className="muted">no data</span>
  const difference = Math.round((pricePerKg - previousPricePerKg) * 100) / 100
  if (difference === 0) return <>unchanged</>
  return (
    <span className={difference > 0 ? 'up' : 'down'}>
      {difference > 0 ? '+' : '−'}
      {formatMoney(Math.abs(difference), 'INR')}
    </span>
  )
}

function MandiDetail({ commodity, state }: { commodity: string; state: string }) {
  const [page, setPage] = useState(0)
  const [markets, setMarkets] = useState<Page<MandiMarketPrice> | null>(null)
  const [history, setHistory] = useState<MandiDay[]>([])
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchMandiMarkets(commodity, state, page, controller.signal)
      .then(setMarkets)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [commodity, state, page])

  useEffect(() => {
    const controller = new AbortController()
    fetchMandiHistory(commodity, state, HISTORY_DAYS, controller.signal)
      .then(setHistory)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [commodity, state])

  return (
    <section className="detail" aria-label={`${commodity}: markets`}>
      <h2>{commodity}</h2>
      <p className="muted">{state || 'All of India'}, rupees per kg</p>
      {error && (
        <p className="status error" role="alert">
          {error}
        </p>
      )}
      {!markets && !error && <p className="status">Loading…</p>}
      {markets?.totalElements === 0 && <p className="status">No market reported a price for it that day.</p>}
      {markets && markets.totalElements > 0 && (
        <>
          <table>
            <thead>
              <tr>
                <th>Market</th>
                <th className="num">Usual</th>
                <th className="num">Lowest to highest</th>
              </tr>
            </thead>
            <tbody>
              {markets.content.map((m) => (
                <tr key={[m.state, m.district, m.market, m.variety, m.grade].join('/')}>
                  <td>
                    {m.market}
                    <br />
                    <span className="muted">
                      {m.district}, {m.state}
                      {m.variety && m.variety !== 'Other' && m.variety !== commodity && `. ${m.variety}`}
                    </span>
                  </td>
                  <td className="num price-cell">{formatMoney(m.usualPerKg, 'INR')}</td>
                  <td className="num">
                    {formatMoney(m.lowestPerKg, 'INR')} to {formatMoney(m.highestPerKg, 'INR')}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
          {markets.totalPages > 1 && (
            <div className="pager">
              <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>
                Previous
              </button>
              <span>
                Page {markets.page + 1} of {markets.totalPages} ({count.format(markets.totalElements)} prices)
              </span>
              <button type="button" disabled={page + 1 >= markets.totalPages} onClick={() => setPage(page + 1)}>
                Next
              </button>
            </div>
          )}
        </>
      )}
      {history.length > 0 && (
        <div className="history">
          <h3>Typical price by day</h3>
          {history.length === 1 && <p className="muted">NEXORA started collecting on this day. A new price is added every evening.</p>}
          <table>
            <thead>
              <tr>
                <th>Day</th>
                <th className="num">Typical price</th>
                <th className="num">Markets</th>
              </tr>
            </thead>
            <tbody>
              {history.map((d) => (
                <tr key={d.date}>
                  <td>{formatDate(d.date)}</td>
                  <td className="num price-cell">{formatMoney(d.pricePerKg, 'INR')}</td>
                  <td className="num">{count.format(d.markets)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
