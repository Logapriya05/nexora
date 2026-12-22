import { useEffect, useState, type FormEvent } from 'react'
import {
  EMPTY_SEARCH,
  fetchAttributes,
  fetchCategories,
  fetchStores,
  formatMoney,
  searchProducts,
  type Attribute,
  type Category,
  type Page,
  type ProductSummary,
  type SearchParams,
  type Store,
} from './api'
import { ProductDetailPanel } from './ProductDetailPanel'

// Each result remembers which search produced it; a result for an older search means "loading".
type Load<T> = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; data: T }
type Tagged<T> = { forSearch: SearchParams; load: Load<T> }

/** Canonical products: search, filters, pagination and the offers for one product. */
export function CatalogView({ onAlertCreated }: { onAlertCreated?: () => void }) {
  const [categories, setCategories] = useState<Category[]>([])
  const [stores, setStores] = useState<Store[]>([])
  const [attributes, setAttributes] = useState<Attribute[]>([])
  const [draft, setDraft] = useState(EMPTY_SEARCH)
  const [search, setSearch] = useState(EMPTY_SEARCH)
  const [tagged, setTagged] = useState<Tagged<Page<ProductSummary>> | null>(null)
  const results: Load<Page<ProductSummary>> =
    tagged && tagged.forSearch === search ? tagged.load : { state: 'loading' }
  const [selectedId, setSelectedId] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    // A failed load only leaves that filter empty; search still works.
    fetchCategories(controller.signal).then(setCategories).catch(() => setCategories([]))
    fetchStores(controller.signal).then(setStores).catch(() => setStores([]))
    fetchAttributes(controller.signal).then(setAttributes).catch(() => setAttributes([]))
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

  const set = (key: keyof SearchParams) => (e: { target: { value: string } }) =>
    setDraft({ ...draft, [key]: e.target.value })

  return (
    <>
      <form className="filters search" onSubmit={submit}>
        <input
          aria-label="Search products"
          placeholder="Search by name, brand or model"
          maxLength={100}
          value={draft.query}
          onChange={(e) => setDraft({ ...draft, query: e.target.value })}
        />
        <button type="submit">Search</button>
        <button type="button" className="secondary" onClick={reset}>
          Clear
        </button>
        <div className="filter-grid">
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
        <select aria-label="Attribute" value={draft.attribute} onChange={set('attribute')}>
          <option value="">Any attribute</option>
          {attributes.map((a) => (
            <option key={`${a.key}:${a.value}`} value={`${a.key}:${a.value}`}>
              {a.key.replace(/_/g, ' ')}: {a.value}
            </option>
          ))}
        </select>
        <select aria-label="Store" value={draft.storeId} onChange={set('storeId')}>
          <option value="">Any store</option>
          {stores.map((s) => (
            <option key={s.id} value={s.id}>
              {s.name}
            </option>
          ))}
        </select>
        <div className="price-range">
          <input aria-label="Minimum price" placeholder="Min ₹" inputMode="decimal" value={draft.minPrice} onChange={set('minPrice')} />
          <input aria-label="Maximum price" placeholder="Max ₹" inputMode="decimal" value={draft.maxPrice} onChange={set('maxPrice')} />
        </div>
        <select aria-label="Availability" value={draft.availability} onChange={set('availability')}>
          <option value="">In-stock offers</option>
          <option value="OUT_OF_STOCK">Out-of-stock offers</option>
          <option value="DISCONTINUED">Discontinued offers</option>
        </select>
        <select aria-label="Freshness" value={draft.freshness} onChange={set('freshness')}>
          <option value="">Any freshness</option>
          <option value="FRESH">fresh</option>
          <option value="AGING">aging</option>
          <option value="STALE">stale</option>
        </select>
        <select aria-label="Sort" value={draft.sort} onChange={set('sort')}>
          <option value="NAME">Name</option>
          <option value="PRICE_ASC">Price: low to high</option>
          <option value="PRICE_DESC">Price: high to low</option>
        </select>
        </div>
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
                    <th className="wide-only">Category</th>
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
                      <td className="wide-only">{categories.find((c) => c.slug === p.categorySlug)?.name ?? p.categorySlug}</td>
                      <td className="num">{p.inStockOfferCount}</td>
                      <td className="num price-cell">{formatMoney(p.lowestPrice, p.currency)}</td>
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
            <ProductDetailPanel key={selectedId} productId={selectedId} onAlertCreated={onAlertCreated} />
          )}
        </aside>
      </main>
    </>
  )
}
