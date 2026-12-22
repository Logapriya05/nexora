import { useEffect, useState } from 'react'
import { fetchFollowed, formatMoney, setFollowed, type FollowedProduct } from './api'
import { ProductImage } from './ProductImage'
import { hrefTo } from './route'
import { LoadError } from './LoadError'

/** Products the user follows, with their current lowest price. */
export function FollowedView() {
  const [products, setProducts] = useState<FollowedProduct[] | null>(null)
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
      reload()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main>
      <section className="results">
        <h2>Followed products</h2>
        <p className="muted">To be notified about a price, open a product and set a price alert.</p>
        {error && <LoadError message={error} canRetry={products === null} />}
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
                <th className="wide-only">Since</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {products.map((p) => (
                <tr key={p.productId}>
                  <td>
                    <a className="with-picture" href={hrefTo('product', p.productId)}>
                      <ProductImage name={p.imageKey} size="small" />
                      <span>
                        <strong>{p.model}</strong>
                        <span className="muted">{p.brand}</span>
                      </span>
                    </a>
                  </td>
                  <td className="num">{formatMoney(p.lowestPrice, p.currency)}</td>
                  <td className="num">{p.activeAlerts}</td>
                  <td className="wide-only">{new Date(p.followedAt).toLocaleDateString('en-IN')}</td>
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
    </main>
  )
}
