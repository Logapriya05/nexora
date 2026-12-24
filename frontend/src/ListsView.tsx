import { useCallback, useEffect, useState, type FormEvent } from 'react'
import {
  EMPTY_SEARCH,
  addListItem,
  createList,
  deleteList,
  fetchList,
  fetchProfile,
  fetchLists,
  formatMoney,
  removeListItem,
  runOptimization,
  searchProducts,
  updateListItem,
  type ListDetail,
  type ListSummary,
  type OptimizationRun,
  type ProductSummary,
} from './api'
import { OptimizationPanel } from './OptimizationPanel'
import { ProductImage } from './ProductImage'
import { hrefTo } from './route'
import { LoadError } from './LoadError'

type Load<T> = { state: 'loading' } | { state: 'error'; message: string } | { state: 'ready'; data: T }

/** @param compareAtOnce show the comparison of the first list without a click (demo accounts) */
export function ListsView({ compareAtOnce = false }: { compareAtOnce?: boolean }) {
  const [lists, setLists] = useState<Load<ListSummary[]>>({ state: 'loading' })
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [newName, setNewName] = useState('')
  const [formError, setFormError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const reload = useCallback((select?: number | null) => {
    fetchLists()
      .then((data) => {
        setLists({ state: 'ready', data })
        if (select !== undefined) setSelectedId(select)
        else setSelectedId((current) => current ?? data[0]?.id ?? null)
      })
      .catch((e: Error) => setLists({ state: 'error', message: e.message }))
  }, [])

  useEffect(() => reload(), [reload])

  function onCreate(e: FormEvent) {
    e.preventDefault()
    const name = newName.trim()
    if (!name) {
      setFormError('Enter a list name.')
      return
    }
    setBusy(true)
    setFormError(null)
    createList(name)
      .then((created) => {
        setNewName('')
        reload(created.id)
      })
      .catch((err: Error) => setFormError(err.message))
      .finally(() => setBusy(false))
  }

  return (
    <div className="layout lists-layout">
      <section className="results" aria-label="Shopping lists">
        <h2>Your lists</h2>
        <form className="filters" onSubmit={onCreate}>
          <input
            aria-label="New list name"
            placeholder="New list name"
            maxLength={120}
            value={newName}
            onChange={(e) => setNewName(e.target.value)}
          />
          <button type="submit" disabled={busy}>
            Create
          </button>
        </form>
        {formError && (
          <p className="status error" role="alert">
            {formError}
          </p>
        )}
        {lists.state === 'loading' && <p className="status">Loading lists…</p>}
        {lists.state === 'error' && <LoadError message={lists.message} />}
        {lists.state === 'ready' && lists.data.length === 0 && (
          <p className="status">No lists yet. Create one, then add products to compare stores.</p>
        )}
        {lists.state === 'ready' && lists.data.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Name</th>
                <th className="num">Items</th>
              </tr>
            </thead>
            <tbody>
              {lists.data.map((l) => (
                <tr
                  key={l.id}
                  className={l.id === selectedId ? 'selected' : undefined}
                  onClick={() => setSelectedId(l.id)}
                >
                  <td>
                    <button type="button" className="link" onClick={() => setSelectedId(l.id)}>
                      {l.name}
                    </button>
                  </td>
                  <td className="num">{l.itemCount}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>

      <section className="detail" aria-label="List detail">
        {selectedId === null ? (
          <p className="status">Select a list to see its items and compare plans.</p>
        ) : (
          <ListDetailPanel
            key={selectedId}
            listId={selectedId}
            compareAtOnce={compareAtOnce}
            onChanged={() => reload()}
            onDeleted={() => reload(null)}
          />
        )}
      </section>
    </div>
  )
}

function ListDetailPanel({
  listId,
  compareAtOnce,
  onChanged,
  onDeleted,
}: {
  listId: number
  compareAtOnce: boolean
  onChanged: () => void
  onDeleted: () => void
}) {
  const [list, setList] = useState<Load<ListDetail>>({ state: 'loading' })
  const [actionError, setActionError] = useState<string | null>(null)
  const [maxStores, setMaxStores] = useState(3)
  const [excludeStale, setExcludeStale] = useState(false)
  const [run, setRun] = useState<Load<OptimizationRun> | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchList(listId, controller.signal)
      .then((data) => {
        setList({ state: 'ready', data })
        if (!compareAtOnce || data.items.length === 0) return
        setRun({ state: 'loading' })
        return runOptimization(listId, 3, false)
          .then((result) => setRun({ state: 'ready', data: result }))
          .catch((e: Error) => setRun({ state: 'error', message: e.message }))
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setList({ state: 'error', message: e.message })
      })
    return () => controller.abort()
  }, [listId, compareAtOnce])

  useEffect(() => {
    const controller = new AbortController()
    fetchProfile(controller.signal)
      .then(({ preferences }) => {
        if (!preferences) return
        setMaxStores(preferences.maxStores)
        setExcludeStale(preferences.excludeStale)
      })
      .catch(() => {}) // the standard choices stay
    return () => controller.abort()
  }, [])

  function apply(p: Promise<ListDetail>) {
    setActionError(null)
    p.then((data) => {
      setList({ state: 'ready', data })
      setRun(null) // the list changed, so an earlier comparison no longer applies
      onChanged()
    }).catch((e: Error) => setActionError(e.message))
  }

  function onOptimize() {
    setRun({ state: 'loading' })
    runOptimization(listId, maxStores, excludeStale)
      .then((data) => setRun({ state: 'ready', data }))
      .catch((e: Error) => setRun({ state: 'error', message: e.message }))
  }

  function onDelete() {
    setActionError(null)
    deleteList(listId)
      .then(onDeleted)
      .catch((e: Error) => setActionError(e.message))
  }

  if (list.state === 'loading') return <p className="status">Loading list…</p>
  if (list.state === 'error')
    return <LoadError message={list.message} />

  const detail = list.data
  return (
    <div>
      <div className="row-between">
        <h2>{detail.name}</h2>
        <button type="button" className="secondary" onClick={onDelete}>
          Delete list
        </button>
      </div>
      {actionError && (
        <p className="status error" role="alert">
          {actionError}
        </p>
      )}

      <AddProductForm
        existing={detail.items.map((i) => i.productId)}
        onAdd={(productId, quantity) => apply(addListItem(listId, productId, quantity))}
      />

      {detail.items.length === 0 ? (
        <p className="status">This list is empty. Search for a product above to add it.</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th>Product</th>
              <th className="num">Lowest price</th>
              <th className="num">Qty</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {detail.items.map((item) => (
              <tr key={item.id}>
                <td>
                  <a className="with-picture" href={hrefTo('product', item.productId)}>
                    <ProductImage name={item.imageKey} size="small" />
                    <span>
                      <strong>{item.model}</strong>
                      <span className="muted">
                        {item.productStatus === 'DISCONTINUED'
                          ? 'Not compared any more. Remove it to compare the rest.'
                          : `${item.brand} · ${item.inStockOfferCount} store${item.inStockOfferCount === 1 ? '' : 's'}`}
                      </span>
                    </span>
                  </a>
                </td>
                <td className="num">{formatMoney(item.lowestPrice, item.currency)}</td>
                <td className="num">
                  <input
                    className="qty"
                    type="number"
                    min={1}
                    max={99}
                    aria-label={`Quantity of ${item.brand} ${item.model}`}
                    defaultValue={item.quantity}
                    onBlur={(e) => {
                      const q = Number(e.target.value)
                      if (q === item.quantity) return
                      if (!Number.isInteger(q) || q < 1 || q > 99) {
                        setActionError('Quantity must be a whole number from 1 to 99.')
                        e.target.value = String(item.quantity)
                        return
                      }
                      apply(updateListItem(listId, item.id, q))
                    }}
                  />
                </td>
                <td>
                  <button type="button" className="link" aria-label={`Remove ${item.brand} ${item.model}`} onClick={() => apply(removeListItem(listId, item.id))}>
                    <span className="wide-only">Remove</span>
                    <span className="narrow-only" aria-hidden="true">✕</span>
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <h3>Cheapest way to buy this list</h3>
      <div className="filters">
        <label>
          Max stores{' '}
          <select value={maxStores} onChange={(e) => setMaxStores(Number(e.target.value))}>
            {[1, 2, 3, 4, 5].map((n) => (
              <option key={n} value={n}>
                {n}
              </option>
            ))}
          </select>
        </label>
        <label>
          <input type="checkbox" checked={excludeStale} onChange={(e) => setExcludeStale(e.target.checked)} /> Exclude
          stale prices
        </label>
        <button type="button" onClick={onOptimize} disabled={detail.items.length === 0 || run?.state === 'loading'}>
          {run?.state === 'loading' ? 'Calculating…' : 'Find the cheapest way'}
        </button>
      </div>
      {run?.state === 'error' && (
        <p className="status error" role="alert">
          {run.message}
        </p>
      )}
      {run?.state === 'ready' && <OptimizationPanel run={run.data} />}
    </div>
  )
}

function AddProductForm({ existing, onAdd }: { existing: number[]; onAdd: (productId: number, qty: number) => void }) {
  const [query, setQuery] = useState('')
  const [results, setResults] = useState<Load<ProductSummary[]> | null>(null)
  const [quantity, setQuantity] = useState(1)

  function onSearch(e: FormEvent) {
    e.preventDefault()
    setResults({ state: 'loading' })
    searchProducts({ ...EMPTY_SEARCH, query })
      .then((page) => setResults({ state: 'ready', data: page.content }))
      .catch((err: Error) => setResults({ state: 'error', message: err.message }))
  }

  return (
    <div className="add-product">
      <form className="filters" onSubmit={onSearch}>
        <input
          aria-label="Search products to add"
          placeholder="Search products to add (e.g. rice, tomato)"
          value={query}
          maxLength={100}
          onChange={(e) => setQuery(e.target.value)}
        />
        <input
          className="qty"
          type="number"
          min={1}
          max={99}
          aria-label="Quantity to add"
          value={quantity}
          onChange={(e) => setQuantity(Math.min(99, Math.max(1, Number(e.target.value) || 1)))}
        />
        <button type="submit" className="secondary">
          Search
        </button>
      </form>
      {results?.state === 'loading' && <p className="status">Searching…</p>}
      {results?.state === 'error' && (
        <p className="status error" role="alert">
          {results.message}
        </p>
      )}
      {results?.state === 'ready' && results.data.length === 0 && <p className="status">No products found.</p>}
      {results?.state === 'ready' && results.data.length > 0 && (
        <ul className="picker">
          {results.data.map((p) => (
            <li key={p.id}>
              <span>
                {p.brand} {p.model} <span className="muted">{p.title}</span>
              </span>
              <button
                type="button"
                className="link"
                disabled={existing.includes(p.id)}
                onClick={() => onAdd(p.id, quantity)}
              >
                {existing.includes(p.id) ? 'In list' : `Add ×${quantity}`}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
