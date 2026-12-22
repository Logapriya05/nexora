import { useEffect, useState } from 'react'
import { fetchFollowed, formatMoney, setFollowed, type FollowedProduct } from './api'
import { ProductDetailPanel } from './ProductDetailPanel'

/** Products the user follows, with their current lowest price. */
export function FollowedView({ onAlertCreated }: { onAlertCreated: () => void }) {
  const [products, setProducts] = useState<FollowedProduct[] | null>(null)
  const [selectedId, setSelectedId] = useState<number | null>(null)
  const [version, setVersion] = useState(0)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const reload = () => setVersion((v) => v + 1)

  useEffect(() => {
    const controller = new AbortController()
    fetchFollowed(controller.signal)
      .then(setProducts)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [version])

  async function unfollow(productId: number) {
    setBusy(true)
    setError(null)
    try {
      await setFollowed(productId, false)
      if (selectedId === productId) setSelectedId(null)
      reload()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="layout">
      <section className="results">
        <h2>Followed products</h2>
        <p className="muted">To be notified about a price, open a product and set a price alert.</p>
        {error && (
          <p className="status error" role="alert">
            {error}
          </p>
        )}
        {!products && !error && <p className="status">Loading…</p>}
        {products?.length === 0 && (
          <p className="status">You follow no products yet. Open one in the catalog and choose Follow.</p>
        )}
        {products && products.length > 0 && (
          <table className="plain">
            <thead>
              <tr>
                <th>Product</th>
                <th className="num">Lowest price</th>
                <th className="num">Alerts</th>
                <th>Since</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {products.map((p) => (
                <tr key={p.productId} className={p.productId === selectedId ? 'selected' : undefined}>
                  <td>
                    <button type="button" className="link" onClick={() => setSelectedId(p.productId)}>
                      {p.brand} {p.model}
                    </button>
                    <div className="muted">{p.title}</div>
                  </td>
                  <td className="num">{formatMoney(p.lowestPrice, p.currency)}</td>
                  <td className="num">{p.activeAlerts}</td>
                  <td>{new Date(p.followedAt).toLocaleDateString('en-IN')}</td>
                  <td>
                    <button type="button" className="link" disabled={busy} onClick={() => unfollow(p.productId)}>
                      Unfollow
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
      <aside className="detail">
        {selectedId === null ? (
          <p className="status">Select a product to see its offers.</p>
        ) : (
          <ProductDetailPanel
            key={selectedId}
            productId={selectedId}
            onFollowChanged={reload}
            onAlertCreated={() => {
              reload()
              onAlertCreated()
            }}
          />
        )}
      </aside>
    </main>
  )
}
