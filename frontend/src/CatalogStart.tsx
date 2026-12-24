import { useEffect, useState } from 'react'
import { fetchHome, formatMoney, type Home, type PriceDrop } from './api'
import { ProductImage } from './ProductImage'
import { hrefTo } from './route'

/** Above the full catalog: the categories and today's price drops. Shows nothing when they cannot be read; the search still works. */
export function CatalogStart() {
  const [home, setHome] = useState<Home | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchHome(controller.signal)
      .then(setHome)
      .catch(() => {})
    return () => controller.abort()
  }, [])

  if (!home) return null
  return (
    <>
      <section className="catalog-start">
        <h2>Categories</h2>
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
      {home.priceDrops.length > 1 && (
        <section className="catalog-start">
          <h2>Biggest price drops today</h2>
          <div className="cards">
            {home.priceDrops.slice(0, 4).map((d) => (
              <DropCard key={d.productId} drop={d} />
            ))}
          </div>
        </section>
      )}
      <h2 className="catalog-all">All products</h2>
    </>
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
