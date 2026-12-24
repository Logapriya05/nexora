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
import { CatalogStart } from './CatalogStart'
import { ProductImage } from './ProductImage'
import { hrefTo } from './route'
import { LoadError } from './LoadError'

// Each result remembers which search produced it; a result for an older search means "loading".
type Load<T> = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; data: T }
type Tagged<T> = { forSearch: SearchParams; load: Load<T> }

const CARDS_PER_PAGE = 24

/** Products as cards, with search and filters. The parent passes a key, so a new address starts a new search. */
export function CatalogView({ category = '', query = '' }: { category?: string; query?: string }) {
  const [initial] = useState<SearchParams>({ ...EMPTY_SEARCH, category, query })
  const [categories, setCategories] = useState<Category[]>([])
  const [stores, setStores] = useState<Store[]>([])
  const [attributes, setAttributes] = useState<Attribute[]>([])
  const [draft, setDraft] = useState(initial)
  const [search, setSearch] = useState(initial)
  const [tagged, setTagged] = useState<Tagged<Page<ProductSummary>> | null>(null)
  const results: Load<Page<ProductSummary>> =
    tagged && tagged.forSearch === search ? tagged.load : { state: 'loading' }
  const [moreFilters, setMoreFilters] = useState(false)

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
    searchProducts(search, controller.signal, CARDS_PER_PAGE)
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

  function turnTo(page: number) {
    setSearch({ ...search, page })
    window.scrollTo(0, 0)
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
        <button type="button" className="secondary" aria-expanded={moreFilters} onClick={() => setMoreFilters(!moreFilters)}>
          {moreFilters ? 'Fewer filters' : 'More filters'}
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
        <select aria-label="Sort" value={draft.sort} onChange={set('sort')}>
          <option value="NAME">Name</option>
          <option value="PRICE_ASC">Price: low to high</option>
          <option value="PRICE_DESC">Price: high to low</option>
        </select>
        {moreFilters && (
          <>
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
          </>
        )}
        </div>
      </form>

      <main>
        {search === initial && !category && !query && <CatalogStart />}
        {results.state === 'loading' && <p className="status">Loading products…</p>}
        {results.state === 'error' && <LoadError message={results.message} />}
        {results.state === 'ready' && results.data.content.length === 0 && (
          <p className="status">No products match these filters. Clear them, or try a shorter word.</p>
        )}
        {results.state === 'ready' && results.data.content.length > 0 && (
          <>
            <div className="cards">
              {results.data.content.map((p) => (
                <ProductCard key={p.id} product={p} />
              ))}
            </div>
            <div className="pager">
              <button type="button" disabled={search.page === 0} onClick={() => turnTo(search.page - 1)}>
                Previous
              </button>
              <span>
                Page {results.data.page + 1} of {results.data.totalPages} ({results.data.totalElements} products)
              </span>
              <button
                type="button"
                disabled={search.page + 1 >= results.data.totalPages}
                onClick={() => turnTo(search.page + 1)}
              >
                Next
              </button>
            </div>
          </>
        )}
      </main>
    </>
  )
}

function ProductCard({ product: p }: { product: ProductSummary }) {
  return (
    <a className="card" href={hrefTo('product', p.id)}>
      <ProductImage name={p.imageKey} />
      <span className="muted">{p.brand}</span>
      <strong className="card-name">{p.model}</strong>
      <span className="muted">{p.variant}</span>
      <span className="card-price">
        {p.lowestPrice === null ? 'Out of stock' : formatMoney(p.lowestPrice, p.currency)}
        {p.unitPrice && p.lowestPrice !== null && p.unitPrice.amount !== p.lowestPrice && (
          <span className="muted">
            {' '}
            {formatMoney(p.unitPrice.amount, p.currency)}/{p.unitPrice.unit}
          </span>
        )}
      </span>
      {p.inStockOfferCount > 0 && (
        <span className="muted">
          {p.inStockOfferCount} store{p.inStockOfferCount === 1 ? '' : 's'}
          {p.highestPrice !== null && p.highestPrice !== p.lowestPrice && `, up to ${formatMoney(p.highestPrice, p.currency)}`}
        </span>
      )}
    </a>
  )
}
