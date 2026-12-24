import { useEffect, useState, type FormEvent } from 'react'
import {
  EMPTY_SEARCH,
  createProductFromListing,
  decideReview,
  fetchCategories,
  fetchProduct,
  fetchReviews,
  formatMoney,
  searchProducts,
  type Category,
  type Page,
  type ProductDetail,
  type ProductSummary,
  type ReviewItem,
} from './api'
import { LoadError } from './LoadError'

type Status = 'NEEDS_REVIEW' | 'PENDING' | 'MATCHED' | 'REJECTED'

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
            <option value="MATCHED">Matched (correct a wrong match)</option>
            <option value="REJECTED">Rejected (link it after all)</option>
          </select>
        </div>
        {done && <p role="status">{done}</p>}
        {error && <LoadError message={error} canRetry={queue === null} />}
        {!queue && !error && <p className="status">Loading the queue…</p>}
        {queue && queue.content.length === 0 && <p className="status">Nothing to review here.</p>}
        {queue && queue.content.length > 0 && (
          <>
            <table>
              <thead>
                <tr>
                  <th>Listing</th>
                  <th>{status === 'MATCHED' ? 'Linked product' : 'Suggested product'}</th>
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
                        {item.storeName} · {formatMoney(item.price, item.currency)}{' '}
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
  // Already matched or rejected: the only thing left to do is move it to the right product.
  const decided = item.matchStatus === 'MATCHED' || item.matchStatus === 'REJECTED'
  const [query, setQuery] = useState(item.brand ?? '')
  const [found, setFound] = useState<ProductSummary[] | null>(null)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function search(e: FormEvent) {
    e.preventDefault()
    setError(null)
    try {
      setFound((await searchProducts({ ...EMPTY_SEARCH, query })).content)
    } catch (err) {
      setError((err as Error).message)
    }
  }

  async function decide(action: 'APPROVE' | 'REJECT' | 'REASSIGN') {
    setBusy(true)
    setError(null)
    try {
      await decideReview(item.listingId, action, action === 'REJECT' ? null : product!.id, note)
      onDecided(action === 'REJECT' ? `Rejected “${item.title}”.` : `Linked “${item.title}” to ${product!.title}.`)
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
        {item.barcode && <> · barcode {item.barcode}</>}
      </p>
      <Comparison item={item} productId={product?.id ?? null} />
      <h3>{decided ? 'Last decision' : 'Why it was held'}</h3>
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
        {decided ? (
          <button
            type="button"
            disabled={busy || product === null || product.id === item.suggestedProductId}
            onClick={() => decide('REASSIGN')}
          >
            Move to this product
          </button>
        ) : (
          <>
            <button type="button" disabled={busy || product === null} onClick={() => decide('APPROVE')}>
              Approve match
            </button>
            <button type="button" className="secondary" disabled={busy} onClick={() => decide('REJECT')}>
              Reject listing
            </button>
          </>
        )}
      </div>
      {!decided && <NewProduct item={item} onCreated={onDecided} />}
    </div>
  )
}

/** The listing next to the product it may belong to, with every difference marked. */
function Comparison({ item, productId }: { item: ReviewItem; productId: number | null }) {
  const [product, setProduct] = useState<ProductDetail | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (productId === null) return
    const controller = new AbortController()
    fetchProduct(productId, controller.signal)
      .then((p) => {
        setProduct(p)
        setError(null)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [productId])

  const shown = product?.id === productId ? product : null
  const attributes = Object.fromEntries((shown?.attributes ?? []).map((a) => [a.key, a.value]))
  const keys = [...new Set([...Object.keys(item.attributes), ...Object.keys(attributes)])].sort()
  return (
    <>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      <table>
        <thead>
          <tr>
            <th />
            <th>Listing</th>
            <th>Product</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <th scope="row">brand</th>
            <td>{item.brand ?? 'not stated'}</td>
            <td>{shown?.brand ?? '—'}</td>
          </tr>
          <tr>
            <th scope="row">model</th>
            <td>{item.model ?? 'not stated'}</td>
            <td>{shown?.model ?? '—'}</td>
          </tr>
          {keys.map((key) => (
            <tr key={key}>
              <th scope="row">{key.replace(/_/g, ' ')}</th>
              <td>{item.attributes[key] ?? 'not stated'}</td>
              <td>
                {shown ? (attributes[key] ?? 'not defined') : '—'}{' '}
                {shown && item.attributes[key] !== attributes[key] && <span className="badge">differs</span>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </>
  )
}

/** For a listing whose product is not in the catalog yet. */
function NewProduct({ item, onCreated }: { item: ReviewItem; onCreated: (message: string) => void }) {
  const [categories, setCategories] = useState<Category[]>([])
  const [form, setForm] = useState({ categoryId: '', brand: item.brand ?? '', model: item.model ?? '', title: item.title })
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchCategories(controller.signal)
      .then(setCategories)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [])

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const created = await createProductFromListing(item.listingId, { ...form, categoryId: Number(form.categoryId) })
      onCreated(`Created product #${created.productId}. Listings linked to it: ${created.listingsMatched}.`)
    } catch (err) {
      setError((err as Error).message)
      setBusy(false)
    }
  }

  return (
    <>
      <h3>Not in the catalog?</h3>
      <p className="muted">Creates a product with the attributes shown above and links this listing to it.</p>
      <form className="filters" onSubmit={submit}>
        <select aria-label="Category" required value={form.categoryId} onChange={(e) => setForm({ ...form, categoryId: e.target.value })}>
          <option value="">Category</option>
          {categories.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name}
            </option>
          ))}
        </select>
        <input aria-label="Brand" placeholder="Brand" required maxLength={120} value={form.brand} onChange={(e) => setForm({ ...form, brand: e.target.value })} />
        <input aria-label="Model" placeholder="Model" required maxLength={120} value={form.model} onChange={(e) => setForm({ ...form, model: e.target.value })} />
        <input aria-label="Product title" placeholder="Title" required maxLength={300} value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} />
        <button type="submit" className="secondary" disabled={busy}>
          Create product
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
