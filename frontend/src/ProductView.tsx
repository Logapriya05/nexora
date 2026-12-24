import { useEffect, useState } from 'react'
import {
  fetchListings,
  fetchProduct,
  fetchProductHistory,
  formatDateTime,
  formatMoney,
  productHistoryFileUrl,
  type Listing,
  type ProductDetail,
  type ProductHistory,
} from './api'
import { AlertForm } from './AlertForm'
import { BuyingAdvicePanel } from './BuyingAdvicePanel'
import { FollowButton } from './FollowButton'
import { FreshnessBadge } from './FreshnessBadge'
import { PriceChart } from './PriceChart'
import { ProductImage } from './ProductImage'
import { hrefTo } from './route'
import { LoadError } from './LoadError'

type State =
  | { state: 'loading' }
  | { state: 'error'; message: string }
  | { state: 'ready'; product: ProductDetail; listings: Listing[] }

/** One product: best price, every store's offer and how the prices moved. The parent passes key={productId}. */
export function ProductView({
  productId,
  onAlertCreated,
}: {
  productId: number
  /** Left out for guests, who cannot follow products or have alerts. */
  onAlertCreated?: () => void
}) {
  const [view, setView] = useState<State>({ state: 'loading' })
  const [days, setDays] = useState(60)
  const [history, setHistory] = useState<ProductHistory | null>(null)
  const [historyError, setHistoryError] = useState<string | null>(null)
  const [chosen, setChosen] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([fetchProduct(productId, controller.signal), fetchListings(productId, controller.signal)])
      .then(([product, listings]) => setView({ state: 'ready', product, listings }))
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setView({ state: 'error', message: e.message })
      })
    return () => controller.abort()
  }, [productId])

  useEffect(() => {
    const controller = new AbortController()
    fetchProductHistory(productId, days, controller.signal)
      .then((data) => {
        setHistory(data)
        setHistoryError(null)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setHistoryError(e.message)
      })
    return () => controller.abort()
  }, [productId, days])

  if (view.state === 'loading') return <p className="status">Loading product…</p>
  if (view.state === 'error')
    return <LoadError message={view.message} />

  const { product, listings } = view
  // A discontinued offer is no choice any more; its history stays in Listings.
  const offers = listings
    .filter((l) => l.availability !== 'DISCONTINUED')
    .sort((a, b) => Number(b.availability === 'IN_STOCK') - Number(a.availability === 'IN_STOCK') || a.price - b.price)
  const retired = product.status === 'DISCONTINUED'
  const best = offers.find((l) => l.availability === 'IN_STOCK')
  const saving = product.lowestPrice !== null && product.highestPrice !== null ? product.highestPrice - product.lowestPrice : 0
  const highlighted = chosen ?? best?.id ?? offers[0]?.id ?? null
  const sellers = history?.sellers.filter((s) => s.points.length > 0 && (retired || offers.some((o) => o.id === s.listing.id))) ?? []

  return (
    <main className="product">
      <p className="crumbs">
        <a href={hrefTo('catalog')}>Catalog</a> / <a href={hrefTo('catalog', product.category.slug)}>{product.category.name}</a>
      </p>
      <section className="results product-top">
        <ProductImage name={product.imageKey} size="large" />
        <div className="product-info">
          <p className="muted">{product.brand}</p>
          <h1>{product.model}</h1>
          {product.variant && <p className="variant">{product.variant}</p>}
          {best ? (
            <>
              <p className="best-price">
                {formatMoney(best.price, best.currency)}
                {product.unitPrice && (
                  <span className="muted">
                    {' '}
                    {formatMoney(product.unitPrice.amount, best.currency)} per {product.unitPrice.unit}
                  </span>
                )}
              </p>
              <p>
                {best.freshness === 'FRESH' ? 'Best price today' : 'Best known price'}, at <strong>{best.storeName}</strong>.
                {best.freshness !== 'FRESH' && ` Last seen on ${formatDateTime(best.lastObservedAt)}, so check it at the store.`}
                {saving > 0 && ` ${formatMoney(saving, best.currency)} less than the dearest store.`}
              </p>
            </>
          ) : (
            <p className="status">{retired
                ? 'NEXORA does not compare this product any more. It is about groceries now.'
                : 'No store has this in stock right now.'}</p>
          )}
          <BuyingAdvicePanel productId={product.id} currency={product.currency} />
          {onAlertCreated ? (
            <div className="product-actions">
              <FollowButton productId={product.id} />
              {!retired && <AlertForm productId={product.id} currency={product.currency} onCreated={onAlertCreated} />}
            </div>
          ) : (
            <p className="muted">
              <a href={hrefTo('login')}>Log in</a> to follow this product or set a price alert.
            </p>
          )}
        </div>
      </section>

      <div className="layout product-layout">
        <section className="results">
          <h2>
            {offers.length} store{offers.length === 1 ? '' : 's'}
          </h2>
          {offers.length === 0 ? (
            <p className="status">{retired ? 'No store is compared for this product.' : 'No offers for this product yet.'}</p>
          ) : (
            <table className="plain">
              <thead>
                <tr>
                  <th>Store</th>
                  <th className="num">Price</th>
                  <th className="wide-only">Seen</th>
                </tr>
              </thead>
              <tbody>
                {offers.map((l) => (
                  <tr key={l.id} className={l.id === highlighted ? 'selected' : undefined}>
                    <td>
                      <button type="button" className="link" aria-pressed={l.id === highlighted} onClick={() => setChosen(l.id)}>
                        {l.storeName}
                      </button>{' '}
                      {l.id === best?.id && <span className="badge best-badge">best price</span>}
                      {l.availability !== 'IN_STOCK' && <span className="badge">out of stock</span>}
                      <div className="muted">{l.title}</div>
                    </td>
                    <td className="num price-cell">
                      {formatMoney(l.price, l.currency)}
                      {l.shippingCost > 0 && <div className="muted">+ {formatMoney(l.shippingCost, l.currency)} shipping</div>}
                    </td>
                    <td className="wide-only" title={formatDateTime(l.lastObservedAt)}>
                      <FreshnessBadge freshness={l.freshness} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <p className="muted">Delivery and coupons depend on the whole order. Add products to a shopping list to compare the total.</p>
        </section>

        <section className="results">
          <div className="row-between">
            <h2>Price history</h2>
            <select aria-label="Period" value={days} onChange={(e) => setDays(Number(e.target.value))}>
              <option value={30}>Last 30 days</option>
              <option value={60}>Last 60 days</option>
              <option value={90}>Last 90 days</option>
            </select>
          </div>
          {historyError && <LoadError message={historyError} />}
          {!history && !historyError && <p className="status">Loading price history…</p>}
          {history && sellers.length === 0 && <p className="status">No prices recorded in this period.</p>}
          {sellers.length > 0 && <PriceChart sellers={sellers} highlighted={highlighted} />}
          {history && sellers.length > 0 && (
            <p>
              <a href={productHistoryFileUrl(history)} download>
                Download these prices (CSV)
              </a>
            </p>
          )}
        </section>
      </div>
    </main>
  )
}
