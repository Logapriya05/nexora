import { useEffect, useState } from 'react'
import { fetchListings, fetchProduct, formatMoney, type Listing, type ProductDetail } from './api'
import { FollowButton } from './FollowButton'
import { AlertForm } from './AlertForm'
import { FreshnessBadge } from './FreshnessBadge'
import { PriceHistoryPanel } from './PriceHistoryPanel'

type State =
  | { state: 'loading' }
  | { state: 'error'; message: string }
  | { state: 'ready'; product: ProductDetail; listings: Listing[] }

// The parent passes key={productId}, so a new product mounts a fresh panel in the loading state.
export function ProductDetailPanel({
  productId,
  onAlertCreated,
  onFollowChanged,
}: {
  productId: number
  /** Left out for guests, who cannot follow products or have alerts. */
  onAlertCreated?: () => void
  onFollowChanged?: () => void
}) {
  const [view, setView] = useState<State>({ state: 'loading' })
  const [historyFor, setHistoryFor] = useState<number | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    Promise.all([fetchProduct(productId, controller.signal), fetchListings(productId, controller.signal)])
      .then(([product, listings]) => setView({ state: 'ready', product, listings }))
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setView({ state: 'error', message: e.message })
      })
    return () => controller.abort()
  }, [productId])

  if (view.state === 'loading') return <p className="status">Loading product…</p>
  if (view.state === 'error')
    return (
      <p className="status error" role="alert">
        {view.message}
      </p>
    )

  const { product, listings } = view
  return (
    <div>
      <div className="row-between">
        <h2>
          {product.brand} {product.model}
        </h2>
        {onAlertCreated && <FollowButton productId={product.id} onChanged={onFollowChanged} />}
      </div>
      <p className="muted">
        {product.category.name} · {product.status.toLowerCase()}
      </p>
      <dl className="attributes">
        {product.attributes.map((a) => (
          <div key={a.key}>
            <dt>{a.key.replace(/_/g, ' ')}</dt>
            <dd>{a.value}</dd>
          </div>
        ))}
      </dl>

      {onAlertCreated && <AlertForm productId={product.id} currency={product.currency} onCreated={onAlertCreated} />}

      <h3>Offers ({listings.length})</h3>
      {listings.length === 0 ? (
        <p className="status">No matched offers for this product yet.</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th>Store</th>
              <th className="num">Price</th>
              <th>Observed</th>
            </tr>
          </thead>
          <tbody>
            {listings.map((l) => (
              <tr key={l.id} className={l.id === historyFor ? 'selected' : undefined}>
                <td>
                  {l.storeName}{' '}
                  {l.synthetic && <span className="badge">synthetic</span>}
                  <div className="muted">{l.title}</div>
                  <div>{l.availability.replace(/_/g, ' ').toLowerCase()}</div>
                </td>
                <td className="num">
                  {formatMoney(l.price, l.currency)}
                  <div className="muted">
                    {l.shippingCost === 0 ? 'free shipping' : `${formatMoney(l.price + l.shippingCost, l.currency)} with shipping`}
                  </div>
                </td>
                <td>
                  {new Date(l.lastObservedAt).toLocaleDateString('en-IN')}{' '}
                  <FreshnessBadge freshness={l.freshness} />
                  <div>
                    <button type="button" className="link" onClick={() => setHistoryFor(l.id)}>
                      History
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {historyFor !== null && <PriceHistoryPanel key={historyFor} listingId={historyFor} />}
    </div>
  )
}
