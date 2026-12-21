import { useEffect, useState, type FormEvent } from 'react'
import {
  fetchCategories,
  formatMoney,
  searchProducts,
  type Category,
  type Page,
  type ProductSummary,
  type SearchParams,
} from './api'
import { ProductDetailPanel } from './ProductDetailPanel'

// Each result remembers which search produced it; a result for an older search means "loading".
type Load<T> = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; data: T }
type Tagged<T> = { forSearch: SearchParams; load: Load<T> }

const EMPTY_SEARCH: SearchParams = { query: '', category: '', brand: '', page: 0 }

export default function App() {
  const [categories, setCategories] = useState<Category[]>([])
  const [draft, setDraft] = useState(EMPTY_SEARCH)
  const [search, setSearch] = useState(EMPTY_SEARCH)
  const [tagged, setTagged] = useState<Tagged<Page<ProductSummary>> | null>(null)
  const results: Load<Page<ProductSummary>> =
    tagged && tagged.forSearch === search ? tagged.load : { state: 'loading' }
  const [selectedId, setSelectedId] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    // A failed category load only disables the filter; search still works.
    fetchCategories(controller.signal).then(setCategories).catch(() => setCategories([]))
    return () => controller.abort()
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    searchProducts(search, controller.signal)
      .then((data) => setTagged({ forSearch: search, load: { state: 'ready', data } }))
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setTagged({ forSearch: search, load: { state: 'error', message: e.message } })
      })
    return () => controller.abort()
  }, [search])

  function submit(e: FormEvent) {
    e.preventDefault()
    setSearch({ ...draft, page: 0 })
  }

  function reset() {
    setDraft(EMPTY_SEARCH)
    setSearch(EMPTY_SEARCH)
  }

  return (
    <div className="app">
      <header>
        <h1>NEXORA</h1>
        <p className="tagline">Price intelligence catalog</p>
      </header>

      <p className="notice">Demo data: all brands, stores and prices shown here are synthetic.</p>

      <form className="filters" onSubmit={submit}>
        <input
          aria-label="Search products"
          placeholder="Search by name, brand or model"
          maxLength={100}
          value={draft.query}
          onChange={(e) => setDraft({ ...draft, query: e.target.value })}
        />
        <select
          aria-label="Category"
          value={draft.category}
          onChange={(e) => setDraft({ ...draft, category: e.target.value })}
        >
          <option value="">All categories</option>
          {categories.map((c) => (
            <option key={c.id} value={c.slug}>
              {c.parentId ? `— ${c.name}` : c.name}
            </option>
          ))}
        </select>
        <input
          aria-label="Brand"
          placeholder="Brand"
          maxLength={120}
          value={draft.brand}
          onChange={(e) => setDraft({ ...draft, brand: e.target.value })}
        />
        <button type="submit">Search</button>
        <button type="button" className="secondary" onClick={reset}>
          Clear
        </button>
      </form>

      <main className="layout">
        <section className="results">
          {results.state === 'loading' && <p className="status">Loading products…</p>}
          {results.state === 'error' && (
            <p className="status error" role="alert">
              {results.message}
            </p>
          )}
          {results.state === 'ready' && results.data.content.length === 0 && (
            <p className="status">No products match these filters.</p>
          )}
          {results.state === 'ready' && results.data.content.length > 0 && (
            <>
              <table>
                <thead>
                  <tr>
                    <th>Product</th>
                    <th>Category</th>
                    <th className="num">Offers in stock</th>
                    <th className="num">Lowest price</th>
                  </tr>
                </thead>
                <tbody>
                  {results.data.content.map((p) => (
                    <tr
                      key={p.id}
                      className={p.id === selectedId ? 'selected' : undefined}
                      onClick={() => setSelectedId(p.id)}
                    >
                      <td>
                        <button type="button" className="link" onClick={() => setSelectedId(p.id)}>
                          {p.brand} {p.model}
                        </button>
                        <div className="muted">{p.title}</div>
                      </td>
                      <td>{p.categorySlug}</td>
                      <td className="num">{p.inStockOfferCount}</td>
                      <td className="num">{formatMoney(p.lowestPrice, p.currency)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              <div className="pager">
                <button
                  type="button"
                  disabled={search.page === 0}
                  onClick={() => setSearch({ ...search, page: search.page - 1 })}
                >
                  Previous
                </button>
                <span>
                  Page {results.data.page + 1} of {results.data.totalPages} ({results.data.totalElements}{' '}
                  products)
                </span>
                <button
                  type="button"
                  disabled={search.page + 1 >= results.data.totalPages}
                  onClick={() => setSearch({ ...search, page: search.page + 1 })}
                >
                  Next
                </button>
              </div>
            </>
          )}
        </section>

        <aside className="detail">
          {selectedId === null ? (
            <p className="status">Select a product to see its offers.</p>
          ) : (
            <ProductDetailPanel key={selectedId} productId={selectedId} />
          )}
        </aside>
      </main>
    </div>
  )
}
