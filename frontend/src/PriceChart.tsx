import { useState, type PointerEvent } from 'react'
import { formatDate, formatMoney, type ProductHistory } from './api'

type Seller = ProductHistory['sellers'][number]

const WIDTH = 640
const HEIGHT = 260
const LEFT = 84
const RIGHT = 12
const TOP = 12
const BOTTOM = 28

/** Three to five round values that cover the prices. */
function ticks(low: number, high: number): number[] {
  const span = Math.max(high - low, high * 0.05, 1)
  const power = 10 ** Math.floor(Math.log10(span / 3))
  const step = [1, 2, 5, 10].map((n) => n * power).find((s) => span / s <= 4) ?? 10 * power
  const result: number[] = []
  for (let v = Math.floor(low / step) * step; v < high + step; v += step) result.push(v)
  return result
}

/** The chosen store in colour, the others in grey for comparison. Prices hold until the next one, so the lines are steps. */
export function PriceChart({ sellers, highlighted }: { sellers: Seller[]; highlighted: number | null }) {
  const [at, setAt] = useState<number | null>(null)
  const main = sellers.find((s) => s.listing.id === highlighted) ?? sellers[0]
  const others = sellers.filter((s) => s !== main)
  const currency = main.listing.currency

  const all = sellers.flatMap((s) => s.points)
  const times = all.map((p) => Date.parse(p.observedAt))
  const [t0, t1] = [Math.min(...times), Math.max(...times)]
  const lines = ticks(Math.min(...all.map((p) => p.price)), Math.max(...all.map((p) => p.price)))
  const [p0, p1] = [lines[0], lines[lines.length - 1]]
  const x = (t: number) => LEFT + ((t - t0) / (t1 - t0 || 1)) * (WIDTH - LEFT - RIGHT)
  const y = (p: number) => TOP + (1 - (p - p0) / (p1 - p0 || 1)) * (HEIGHT - TOP - BOTTOM)
  const path = (s: Seller) =>
    s.points.map((p, i) => (i === 0 ? `M${x(Date.parse(p.observedAt))},${y(p.price)}` : `H${x(Date.parse(p.observedAt))}V${y(p.price)}`)).join('')

  const shown = main.points[at ?? main.points.length - 1] ?? main.points[main.points.length - 1]
  const { lowest, highest } = main.summary

  function follow(e: PointerEvent<SVGSVGElement>) {
    const box = e.currentTarget.getBoundingClientRect()
    const t = t0 + ((((e.clientX - box.left) / box.width) * WIDTH - LEFT) / (WIDTH - LEFT - RIGHT)) * (t1 - t0)
    let nearest = 0
    main.points.forEach((p, i) => {
      if (Math.abs(Date.parse(p.observedAt) - t) < Math.abs(Date.parse(main.points[nearest].observedAt) - t)) nearest = i
    })
    setAt(nearest)
  }

  return (
    <figure className="price-chart">
      <p className="chart-reading">
        <strong>{formatMoney(shown.price, currency)}</strong> at {main.listing.storeName} on {formatDate(shown.observedAt)}
      </p>
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-label={`Prices from ${formatDate(new Date(t0).toISOString())} to ${formatDate(new Date(t1).toISOString())}. ${main.listing.storeName}: lowest ${formatMoney(lowest, currency)}, highest ${formatMoney(highest, currency)}`}
        onPointerMove={follow}
        onPointerLeave={() => setAt(null)}
      >
        {lines.map((v) => (
          <g key={v}>
            <line className="grid" x1={LEFT} x2={WIDTH - RIGHT} y1={y(v)} y2={y(v)} />
            <text x={LEFT - 8} y={y(v) + 4} textAnchor="end">
              {formatMoney(v, currency)}
            </text>
          </g>
        ))}
        <text x={LEFT} y={HEIGHT - 6}>
          {formatDate(new Date(t0).toISOString())}
        </text>
        <text x={WIDTH - RIGHT} y={HEIGHT - 6} textAnchor="end">
          {formatDate(new Date(t1).toISOString())}
        </text>
        {others.map((s) => (
          <path key={s.listing.id} className="other" d={path(s)} />
        ))}
        <path className="main" d={path(main)} />
        <circle cx={x(Date.parse(shown.observedAt))} cy={y(shown.price)} r="5" />
      </svg>
      <figcaption className="legend">
        <span className="key-main">{main.listing.storeName}</span>
        {others.length > 0 && <span className="key-other">Other stores</span>}
        <span className="muted">Choose a store to highlight it.</span>
      </figcaption>
      <dl className="attributes">
        <div>
          <dt>Lowest</dt>
          <dd>{formatMoney(lowest, currency)}</dd>
        </div>
        <div>
          <dt>Highest</dt>
          <dd>{formatMoney(highest, currency)}</dd>
        </div>
        <div>
          <dt>Price drops</dt>
          <dd>{main.summary.priceDrops}</dd>
        </div>
      </dl>
    </figure>
  )
}
