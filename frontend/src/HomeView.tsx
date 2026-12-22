import { useEffect, useState, type FormEvent } from 'react'
import { fetchHome, formatDateTime, formatMoney, type Home, type PriceDrop, type User } from './api'
import { DemoButton } from './DemoButton'
import { MandiToday } from './MandiToday'
import { ProductImage } from './ProductImage'
import { goTo, hrefTo } from './route'

const count = new Intl.NumberFormat('en-IN')

/** Start page: what NEXORA is for, today's best prices and the ways in. */
export function HomeView({ user, demo, onDemo }: { user: User | null; demo: boolean; onDemo: (user: User) => void }) {
  const [home, setHome] = useState<Home | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [query, setQuery] = useState('')

  useEffect(() => {
    const controller = new AbortController()
    fetchHome(controller.signal)
      .then(setHome)
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [])

  function search(e: FormEvent) {
    e.preventDefault()
    if (query.trim()) goTo('search', query.trim())
    else goTo('catalog')
  }

  const best = home?.priceDrops[0]
  return (
    <main className="home">
      <section className="hero">
        <div>
          <h1>Find the cheapest way to buy your whole list</h1>
          <p>
            NEXORA compares prices across stores, keeps their history and works out which store, or mix of stores, costs
            least with delivery and coupons included.
          </p>
          <form className="hero-search" onSubmit={search}>
            <input
              aria-label="Search products"
              placeholder="Search for tomato, rice, headphones…"
              maxLength={100}
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
            <button type="submit">Search</button>
          </form>
          <div className="hero-actions">
            {user ? (
              <a className="button light" href={hrefTo('lists')}>
                Open your shopping lists
              </a>
            ) : demo ? (
              <DemoButton onStarted={onDemo} secondary />
            ) : (
              <a className="button light" href={hrefTo('login')}>
                Log in
              </a>
            )}
            {!user && demo && <span>No sign-up. Your own shopping list is ready to compare.</span>}
          </div>
        </div>
        {best && (
          <a className="hero-deal" href={hrefTo('product', best.productId)}>
            <span className="hero-deal-label">Best price drop today</span>
            <ProductImage name={best.imageKey} size="large" />
            <strong>{best.model}</strong>
            <span className="hero-price">{formatMoney(best.price, best.currency)}</span>
            <span>
              {Math.round(best.percentBelow)}% below its 30-day average at {best.storeName}
            </span>
          </a>
        )}
      </section>

      {error && (
        <p className="status error" role="alert">
          {error}
        </p>
      )}
      {!home && !error && <p className="status">Loading today’s prices…</p>}

      {home && (
        <>
          <dl className="stats">
            <div>
              <dt>Products</dt>
              <dd>{count.format(home.stats.products)}</dd>
            </div>
            <div>
              <dt>Stores compared</dt>
              <dd>{count.format(home.stats.stores)}</dd>
            </div>
            <div>
              <dt>Prices recorded</dt>
              <dd>{count.format(home.stats.pricePoints)}</dd>
            </div>
            <div>
              <dt>Last update</dt>
              <dd>{home.stats.lastUpdated ? formatDateTime(home.stats.lastUpdated) : '—'}</dd>
            </div>
          </dl>

          {home.priceDrops.length > 1 && (
            <section>
              <div className="section-head">
                <h2>Biggest price drops today</h2>
                <a href={hrefTo('catalog')}>See all products</a>
              </div>
              <div className="cards">
                {home.priceDrops.map((d) => (
                  <DropCard key={d.productId} drop={d} />
                ))}
              </div>
            </section>
          )}

          <MandiToday />

          <section>
            <div className="section-head">
              <h2>Shop by category</h2>
            </div>
            <div className="tiles">
              {home.categories.map((c) => (
                <a key={c.slug} className="tile" href={hrefTo('catalog', c.slug)}>
                  <ProductImage name={c.imageKey} size="small" />
                  <span>
                    <strong>{c.name}</strong>
                    <span className="muted">
                      {c.products} product{c.products === 1 ? '' : 's'}
                    </span>
                  </span>
                </a>
              ))}
            </div>
          </section>

          <section>
            <div className="section-head">
              <h2>What NEXORA does for you</h2>
            </div>
            <div className="points">
              <div>
                <h3>Compares the same product</h3>
                <p>Every store writes a product differently. NEXORA links their offers, and never mixes 128 GB with 256 GB or 1 kg with 5 kg.</p>
              </div>
              <div>
                <h3>Remembers every price</h3>
                <p>See whether today’s price is really low, and set an alert for the price you want to pay.</p>
              </div>
              <div>
                <h3>Plans the whole basket</h3>
                <p>One store or several? It adds up items, delivery, fees and coupons, and explains the answer.</p>
              </div>
            </div>
          </section>
        </>
      )}
    </main>
  )
}

function DropCard({ drop }: { drop: PriceDrop }) {
  return (
    <a className="card" href={hrefTo('product', drop.productId)}>
      <span className="card-tag">{Math.round(drop.percentBelow)}% lower</span>
      <ProductImage name={drop.imageKey} />
      <span className="muted">{drop.brand}</span>
      <strong className="card-name">{drop.model}</strong>
      <span className="card-price">{formatMoney(drop.price, drop.currency)}</span>
      <span className="muted">
        at {drop.storeName}, usually {formatMoney(Math.round(drop.averagePrice), drop.currency)}
      </span>
    </a>
  )
}
