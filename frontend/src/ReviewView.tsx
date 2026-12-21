import { useEffect, useState, type FormEvent } from 'react'
import {
  decideReview,
  fetchReviews,
  formatMoney,
  searchProducts,
  type Page,
  type ProductSummary,
  type ReviewItem,
} from './api'

type Status = 'NEEDS_REVIEW' | 'PENDING'

/** Listings the matcher was not sure about. A reviewer links each one to a product or rejects it. */
export function ReviewView() {
  const [status, setStatus] = useState<Status>('NEEDS_REVIEW')
  const [page, setPage] = useState(0)
  const [version, setVersion] = useState(0)
  const [queue, setQueue] = useState<Page<ReviewItem> | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [selected, setSelected] = useState<ReviewItem | null>(null)
  const [done, setDone] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchReviews(status, page, controller.signal)
      .then((data) => {
        setError(null)
        // Deciding the last row of the last page leaves that page empty: step back.
        if (data.content.length === 0 && page > 0) setPage(page - 1)
        else setQueue(data)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [status, page, version])

  function show(next: Status) {
    setStatus(next)
    setPage(0)
    setQueue(null)
    setSelected(null)
    setDone(null)
  }

  return (
    <main className="layout">
      <section className="results">
        <div className="filters">
          <select aria-label="Queue" value={status} onChange={(e) => show(e.target.value as Status)}>
            <option value="NEEDS_REVIEW">Needs review (possible match found)</option>
            <option value="PENDING">Pending (no matching product)</option>
          </select>
        </div>
        {done && <p role="status">{done}</p>}
        {error && (
          <p className="status error" role="alert">
            {error}
          </p>
        )}
        {!queue && !error && <p className="status">Loading the queue…</p>}
        {queue && queue.content.length === 0 && <p className="status">Nothing to review here.</p>}
        {queue && queue.content.length > 0 && (
          <>
            <table>
              <thead>
                <tr>
                  <th>Listing</th>
                  <th>Suggested product</th>
                  <th className="num">Score</th>
                </tr>
              </thead>
              <tbody>
                {queue.content.map((item) => (
                  <tr
                    key={item.listingId}
                    className={item.listingId === selected?.listingId ? 'selected' : undefined}
                    onClick={() => setSelected(item)}
                  >
                    <td>
                      <button type="button" className="link" onClick={() => setSelected(item)}>
                        {item.title}
                      </button>
                      <div className="muted">
                        {item.storeName} · {formatMoney(item.price, item.currency)}
                        {item.synthetic && <span className="badge">synthetic</span>}
                      </div>
                    </td>
                    <td>{item.suggestedProductTitle ?? '—'}</td>
                    <td className="num">{item.score === null ? '—' : item.score.toFixed(2)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div className="pager">
              <button type="button" disabled={page === 0} onClick={() => setPage(page - 1)}>
                Previous
              </button>
              <span>
                Page {queue.page + 1} of {queue.totalPages} ({queue.totalElements} listings)
              </span>
              <button type="button" disabled={page + 1 >= queue.totalPages} onClick={() => setPage(page + 1)}>
                Next
              </button>
            </div>
          </>
        )}
      </section>
      <aside className="detail">
        {selected === null ? (
          <p className="status">Select a listing to decide on it.</p>
        ) : (
          <Decision
            key={selected.listingId}
            item={selected}
            onDecided={(message) => {
              setDone(message)
              setSelected(null)
              setVersion((v) => v + 1)
            }}
          />
        )}
      </aside>
    </main>
  )
}

function Decision({ item, onDecided }: { item: ReviewItem; onDecided: (message: string) => void }) {
  const [product, setProduct] = useState<{ id: number; title: string } | null>(
    item.suggestedProductId === null ? null : { id: item.suggestedProductId, title: item.suggestedProductTitle ?? '' },
  )
  const [query, setQuery] = useState(item.brand ?? '')
  const [found, setFound] = useState<ProductSummary[] | null>(null)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function search(e: FormEvent) {
    e.preventDefault()
    setError(null)
    try {
      setFound((await searchProducts({ query, category: '', brand: '', page: 0 })).content)
    } catch (err) {
      setError((err as Error).message)
    }
  }

  async function decide(action: 'APPROVE' | 'REJECT') {
    setBusy(true)
    setError(null)
    try {
      await decideReview(item.listingId, action, action === 'APPROVE' ? product!.id : null, note)
      onDecided(action === 'APPROVE' ? `Linked “${item.title}” to ${product!.title}.` : `Rejected “${item.title}”.`)
    } catch (err) {
      setError((err as Error).message)
      setBusy(false)
    }
  }

  return (
    <div>
      <h2>{item.title}</h2>
      <p className="muted">
        {item.storeName} · {item.sourceName}
      </p>
      {Object.keys(item.attributes).length > 0 && (
        <dl className="attributes">
          {Object.entries(item.attributes).map(([k, v]) => (
            <div key={k}>
              <dt>{k}</dt>
              <dd>{v}</dd>
            </div>
          ))}
        </dl>
      )}
      <h3>Why it was held</h3>
      {item.reasons ? (
        <ul className="notes">
          {item.reasons.split('; ').map((reason) => (
            <li key={reason}>{reason}</li>
          ))}
        </ul>
      ) : (
        <p className="status">No matcher result is stored for this listing.</p>
      )}

      <h3>Product</h3>
      <p>{product ? <strong>{product.title}</strong> : <span className="status">None chosen.</span>}</p>
      <form className="filters" onSubmit={search}>
        <input aria-label="Find a product" placeholder="Find another product" maxLength={100} value={query} onChange={(e) => setQuery(e.target.value)} />
        <button type="submit" className="secondary">
          Find
        </button>
      </form>
      {found && found.length === 0 && <p className="status">No products found.</p>}
      {found && found.length > 0 && (
        <ul className="picker">
          {found.map((p) => (
            <li key={p.id}>
              <span>{p.title}</span>
              <button type="button" className="link" onClick={() => setProduct({ id: p.id, title: p.title })}>
                Choose
              </button>
            </li>
          ))}
        </ul>
      )}

      <div className="filters">
        <input aria-label="Note" placeholder="Note for the audit trail (optional)" maxLength={300} value={note} onChange={(e) => setNote(e.target.value)} />
      </div>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <div className="filters">
        <button type="button" disabled={busy || product === null} onClick={() => decide('APPROVE')}>
          Approve match
        </button>
        <button type="button" className="secondary" disabled={busy} onClick={() => decide('REJECT')}>
          Reject listing
        </button>
      </div>
    </div>
  )
}
