import { useEffect, useState } from 'react'
import { fetchMandiOverview, formatDate, formatMoney, type MandiOverview } from './api'
import { ProductImage } from './ProductImage'
import { hrefTo } from './route'

/** Everyday vegetables and fruit, as the source spells them, with a picture that ships with the page. */
const SHOWN = [
  ['Tomato', 'tomato'],
  ['Onion', 'onion'],
  ['Potato', 'potato'],
  ['Banana', 'banana'],
  ['Carrot', 'carrot'],
  ['Green Chilli', 'chilli'],
]

/** Start page: a few real wholesale prices. Shows nothing while there are none, because the rest of the page works without. */
export function MandiToday() {
  const [overview, setOverview] = useState<MandiOverview | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchMandiOverview('', controller.signal)
      .then(setOverview)
      .catch(() => {}) // the page of mandi prices reports errors
    return () => controller.abort()
  }, [])

  const items = SHOWN.flatMap(([name, picture]) => {
    const commodity = overview?.commodities.find((c) => c.name === name)
    return commodity ? [{ ...commodity, picture }] : []
  })
  if (!overview?.priceDate || items.length === 0) return null
  return (
    <section className="mandi-today">
      <div className="section-head">
        <div>
          <h2>Real mandi prices</h2>
          <span className="muted">
            Official wholesale prices of {formatDate(overview.priceDate)}, per kg, the middle of all markets. Not shop prices.
          </span>
        </div>
        <a href={hrefTo('mandi')}>See all {overview.commodities.length} products</a>
      </div>
      <div className="tiles">
        {items.map((c) => (
          <a key={c.name} className="tile" href={hrefTo('mandi', c.name)}>
            <ProductImage name={c.picture} size="small" />
            <span>
              <strong>{formatMoney(c.pricePerKg, 'INR')}</strong>
              <span className="muted">{c.name}</span>
            </span>
          </a>
        ))}
      </div>
    </section>
  )
}
