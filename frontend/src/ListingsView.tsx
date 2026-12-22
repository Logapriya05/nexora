import { useEffect, useState, type FormEvent } from 'react'
import {
  fetchStores,
  formatDateTime,
  formatMoney,
  searchListings,
  type ListingFilters,
  type ListingRow,
  type Page,
  type Store,
} from './api'
import { FreshnessBadge } from './FreshnessBadge'
import { PriceHistoryPanel } from './PriceHistoryPanel'

type Load<T> = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; data: T }
type Tagged<T> = { forFilters: ListingFilters; load: Load<T> }

const EMPTY: ListingFilters = {
  query: '',
  storeId: '',
  matchStatus: '',
  availability: '',
  freshness: '',
  minPrice: '',
  maxPrice: '',
  sort: 'OBSERVED_DESC',
  page: 0,
}

const label = (value: string) => value.replace(/_/g, ' ').toLowerCase()

/** Every seller listing, including unmatched ones, with match status, freshness and price history. */
export function ListingsView() {
  const [stores, setStores] = useState<Store[]>([])
  const [draft, setDraft] = useState(EMPTY)
  const [filters, setFilters] = useState(EMPTY)
  const [tagged, setTagged] = useState<Tagged<Page<ListingRow>> | null>(null)
  const results: Load<Page<ListingRow>> = tagged && tagged.forFilters === filters ? tagged.load : { state: 'loading' }
  const [selectedId, setSelectedId] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchStores(controller.signal).then(setStores).catch(() => setStores([]))
    return () => controller.abort()
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    searchListings(filters, controller.signal)
      .then((data) => setTagged({ forFilters: filters, load: { state: 'ready', data } }))
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setTagged({ forFilters: filters, load: { state: 'error', message: e.message } })
      })
    return () => controller.abort()
  }, [filters])

  function submit(e: FormEvent) {
    e.preventDefault()
    setFilters({ ...draft, page: 0 })
  }

  const set = (key: keyof ListingFilters) => (e: { target: { value: string } }) =>
    setDraft({ ...draft, [key]: e.target.value })

  return (
    <>
      <form className="filters search" onSubmit={submit}>
        <input aria-label="Search listings" placeholder="Search title or brand" maxLength={100} value={draft.query} onChange={set('query')} />
        <button type="submit">Search</button>
        <button
          type="button"
          className="secondary"
          onClick={() => {
            setDraft(EMPTY)
            setFilters(EMPTY)
          }}
        >
          Clear
        </button>
        <div className="filter-grid three">
        <select aria-label="Store" value={draft.storeId} onChange={set('storeId')}>
          <option value="">All stores</option>
          {stores.map((s) => (
            <option key={s.id} value={s.id}>
              {s.name}
            </option>
          ))}
        </select>
        <select aria-label="Match status" value={draft.matchStatus} onChange={set('matchStatus')}>
          <option value="">Any match status</option>
          {['MATCHED', 'NEEDS_REVIEW', 'PENDING', 'REJECTED'].map((v) => (
            <option key={v} value={v}>
              {label(v)}
            </option>
          ))}
        </select>
        <select aria-label="Availability" value={draft.availability} onChange={set('availability')}>
          <option value="">Any availability</option>
          {['IN_STOCK', 'OUT_OF_STOCK', 'DISCONTINUED'].map((v) => (
            <option key={v} value={v}>
              {label(v)}
            </option>
          ))}
        </select>
        <select aria-label="Freshness" value={draft.freshness} onChange={set('freshness')}>
          <option value="">Any freshness</option>
          {['FRESH', 'AGING', 'STALE'].map((v) => (
            <option key={v} value={v}>
              {label(v)}
            </option>
          ))}
        </select>
        <div className="price-range">
          <input aria-label="Minimum price" placeholder="Min ₹" inputMode="decimal" value={draft.minPrice} onChange={set('minPrice')} />
          <input aria-label="Maximum price" placeholder="Max ₹" inputMode="decimal" value={draft.maxPrice} onChange={set('maxPrice')} />
        </div>
        <select aria-label="Sort" value={draft.sort} onChange={set('sort')}>
          <option value="OBSERVED_DESC">Newest observation</option>
          <option value="PRICE_ASC">Price: low to high</option>
          <option value="PRICE_DESC">Price: high to low</option>
          <option value="TITLE_ASC">Title</option>
        </select>
        </div>
      </form>

      <main className="layout">
        <section className="results">
          {results.state === 'loading' && <p className="status">Loading listings…</p>}
          {results.state === 'error' && (
            <p className="status error" role="alert">
              {results.message}
            </p>
          )}
          {results.state === 'ready' && results.data.content.length === 0 && (
            <p className="status">No listings match these filters.</p>
          )}
          {results.state === 'ready' && results.data.content.length > 0 && (
            <>
              <table>
                <thead>
                  <tr>
                    <th>Listing</th>
                    <th>Match</th>
                    <th className="num">Price</th>
                    <th>Observed</th>
                  </tr>
                </thead>
                <tbody>
                  {results.data.content.map((l) => (
                    <tr key={l.id} className={l.id === selectedId ? 'selected' : undefined} onClick={() => setSelectedId(l.id)}>
                      <td>
                        <button type="button" className="link" onClick={() => setSelectedId(l.id)}>
                          {l.title}
                        </button>
                        <div className="muted">
                          {l.storeName} · {label(l.availability)}{' '}
                          {l.synthetic && <span className="badge">synthetic</span>}
                        </div>
                      </td>
                      <td>
                        <span className={`match match-${l.matchStatus.toLowerCase()}`}>{label(l.matchStatus)}</span>
                      </td>
                      <td className="num price-cell">{formatMoney(l.price, l.currency)}</td>
                      <td>
                        {formatDateTime(l.lastObservedAt)}{' '}
                        <FreshnessBadge freshness={l.freshness} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <div className="pager">
                <button type="button" disabled={filters.page === 0} onClick={() => setFilters({ ...filters, page: filters.page - 1 })}>
                  Previous
                </button>
                <span>
                  Page {results.data.page + 1} of {results.data.totalPages} ({results.data.totalElements} listings)
                </span>
                <button
                  type="button"
                  disabled={filters.page + 1 >= results.data.totalPages}
                  onClick={() => setFilters({ ...filters, page: filters.page + 1 })}
                >
                  Next
                </button>
              </div>
            </>
          )}
        </section>
        <aside className="detail">
          {selectedId === null ? (
            <p className="status">Select a listing to see its price history.</p>
          ) : (
            <PriceHistoryPanel key={selectedId} listingId={selectedId} />
          )}
        </aside>
      </main>
    </>
  )
}
