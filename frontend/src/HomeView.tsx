import { useEffect, useState } from 'react'
import { fetchHome, formatMoney, type Example, type Home, type User } from './api'
import { DemoButton } from './DemoButton'
import { LoadError } from './LoadError'
import { ProductImage } from './ProductImage'
import { hrefTo } from './route'

/** Start page. Shows one thing: a list, the stores, the cheapest way to buy it, and why. */
export function HomeView({ user, demo, onDemo }: { user: User | null; demo: boolean; onDemo: (user: User) => void }) {
  const [home, setHome] = useState<Home | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchHome(controller.signal)
      .then(setHome)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [])

  return (
    <main className="home">
      <section className="hero">
        <h1>Find the cheapest way to buy your groceries</h1>
        <p>
          Write a shopping list. NEXORA adds up the whole bill at every store, with delivery, fees and coupons, and tells you
          where to buy and why.
        </p>
        <div className="hero-actions">
          {user ? (
            <a className="button light" href={hrefTo('lists')}>
              Open your shopping lists
            </a>
          ) : demo ? (
            <DemoButton onStarted={onDemo} secondary />
          ) : (
            <a className="button light" href={hrefTo('login')}>
              Log in to make a list
            </a>
          )}
          {!user && demo && <span>No sign-up. You get this list and can change it.</span>}
        </div>
      </section>

      {error && <LoadError message={error} />}
      {!home && !error && <p className="status">Comparing the stores…</p>}
      {home?.example && <ExampleSteps example={home.example} />}
      {home && !home.example && <p className="status">The example list cannot be compared right now. Your own lists still can.</p>}
    </main>
  )
}

function ExampleSteps({ example: { items, comparison } }: { example: Example }) {
  const { currency } = comparison
  const best = [comparison.singleStore, comparison.baseline, comparison.multiStore].find((p) => p.type === comparison.recommendedPlan)
  if (!best) return null
  const stores = [...comparison.storeCandidates].sort((a, b) => (a.total ?? Infinity) - (b.total ?? Infinity))
  // The first sentence is the answer itself, which step 3 already shows.
  const reasons = comparison.summary.slice(1)

  return (
    <section aria-label="Example">
      <div className="section-head">
        <h2>How it works, with an example</h2>
        <span className="badge sample">Sample prices, not real shops</span>
      </div>
      <ol className="steps">
        <li className="step">
          <h3>Your list</h3>
          <ul className="step-list">
            {items.map((item) => (
              <li key={item.productId}>
                <ProductImage name={item.imageKey} size="small" />
                <span>
                  {item.name}{' '}
                  {/* Some names already end with the size. */}
                  {!item.name.endsWith(item.variant.replace(' ', '')) && <span className="muted">{item.variant}</span>}
                </span>
                <span className="muted">× {item.quantity}</span>
              </li>
            ))}
          </ul>
        </li>

        <li className="step">
          <h3>The whole list at each store</h3>
          <ul className="step-list">
            {stores.map((s) => (
              <li key={s.storeId}>
                <span>
                  {s.storeName}
                  {s.status === 'MISSING_ITEMS' && <span className="muted"> does not have everything</span>}
                  {s.status === 'BELOW_MINIMUM' && <span className="muted"> has a higher minimum order</span>}
                </span>
                <strong>{formatMoney(s.total, currency)}</strong>
              </li>
            ))}
          </ul>
          <p className="muted">With delivery, fees and coupons.</p>
        </li>

        <li className="step step-answer">
          <h3>The cheapest way</h3>
          <p className="step-total">{formatMoney(best.total, currency)}</p>
          <ul className="step-list">
            {best.orders.map((order) => (
              <li key={order.storeId}>
                <span>
                  <strong>{order.storeName}</strong>
                  <span className="muted step-items">
                    {order.lines.length === items.length
                      ? 'everything on the list'
                      : order.lines.map((l) => items.find((i) => i.productId === l.productId)?.name ?? l.productName).join(', ')}
                  </span>
                </span>
                <strong>{formatMoney(order.total, currency)}</strong>
              </li>
            ))}
          </ul>
          <h3>Why</h3>
          <ul className="step-why">
            {reasons.map((reason) => (
              <li key={reason}>{reason}</li>
            ))}
          </ul>
        </li>
      </ol>
    </section>
  )
}
