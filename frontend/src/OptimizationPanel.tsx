import { useState } from 'react'
import { formatMoney, type OptimizationRun, type Plan, type PlanType } from './api'
import { FreshnessBadge } from './FreshnessBadge'

const LABELS: Record<PlanType, string> = {
  BASELINE: 'Lowest price per item',
  SINGLE_STORE: 'Everything from one store',
  MULTI_STORE: 'Best mix of stores',
}

/** Shows every plan the backend evaluated, the recommendation and the cost breakdown behind it. */
export function OptimizationPanel({ run }: { run: OptimizationRun }) {
  const plans = [run.baseline, run.singleStore, run.multiStore]
  const [shown, setShown] = useState<PlanType>(run.recommendedPlan ?? 'SINGLE_STORE')
  const plan = plans.find((p) => p.type === shown) ?? run.singleStore
  const cur = run.currency

  return (
    <div className="optimization">
      <div className={run.status === 'COMPLETED' ? 'summary ok' : 'summary bad'} role="status">
        {run.summary.map((s) => (
          <p key={s}>{s}</p>
        ))}
      </div>
      {run.warnings.length > 0 && (
        <ul className="warnings">
          {run.warnings.map((w) => (
            <li key={w}>{w}</li>
          ))}
        </ul>
      )}

      <div className="plans">
        {plans.map((p) => (
          <button
            key={p.type}
            type="button"
            className={`plan-card${p.type === shown ? ' active' : ''}${p.type === run.recommendedPlan ? ' best' : ''}`}
            onClick={() => setShown(p.type)}
          >
            <span className="plan-name">
              {LABELS[p.type]}{' '}
              {p.type === run.recommendedPlan && <span className="badge">cheapest</span>}
            </span>
            <span className="plan-total">{p.status === 'FEASIBLE' ? formatMoney(p.total, cur) : p.status.toLowerCase()}</span>
            <span className="muted">
              {p.storeCount > 0 ? `${p.storeCount} store${p.storeCount === 1 ? '' : 's'}` : '—'}
            </span>
          </button>
        ))}
      </div>

      <PlanDetail plan={plan} currency={cur} />

      {run.storeCandidates.length > 0 && (
        <>
          <h3>The whole list at each store</h3>
          <table>
            <tbody>
              {run.storeCandidates.map((c) => (
                <tr key={c.storeId}>
                  <td>{c.storeName}</td>
                  <td>
                    {c.status === 'FEASIBLE' && 'can supply everything'}
                    {c.status === 'BELOW_MINIMUM' && 'below minimum order'}
                    {c.status === 'MISSING_ITEMS' && `missing ${c.missingProducts.join(', ')}`}
                  </td>
                  <td className="num">{formatMoney(c.total, cur)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </>
      )}

      <details className="assumptions">
        <summary>How this was calculated</summary>
        <ul>
          {run.assumptions.map((a) => (
            <li key={a}>{a}</li>
          ))}
        </ul>
        <p className="muted">
          Run #{run.runId} · {run.algorithmVersion} · {run.durationMs} ms · {run.stats.offersConsidered} offers
          considered, {run.stats.outOfStockExcluded} out of stock and {run.stats.staleExcluded} stale excluded ·{' '}
          {run.stats.combinationsEvaluated} store assignments checked (limit {run.constraints.maxCombinations})
        </p>
      </details>
    </div>
  )
}

function PlanDetail({ plan, currency }: { plan: Plan; currency: string }) {
  return (
    <div className="plan-detail">
      {plan.explanation.map((e) => (
        <p key={e} className="muted">
          {e}
        </p>
      ))}
      {plan.orders.map((order) => (
        <div key={order.storeId} className="order">
          <h4>
            {order.storeName} {!order.meetsMinimum && <span className="badge fresh-stale">below minimum</span>}
          </h4>
          <table>
            <thead>
              <tr>
                <th>Item</th>
                <th className="num">Unit</th>
                <th className="num">Ship/unit</th>
                <th className="num">Qty</th>
                <th className="num">Cost</th>
              </tr>
            </thead>
            <tbody>
              {order.lines.map((l) => (
                <tr key={l.listingId}>
                  <td>
                    {l.productName}{' '}
                    <FreshnessBadge freshness={l.freshness} />
                    <div className="muted">{l.listingTitle}</div>
                  </td>
                  <td className="num">{formatMoney(l.unitPrice, currency)}</td>
                  <td className="num">{formatMoney(l.unitShipping, currency)}</td>
                  <td className="num">{l.quantity}</td>
                  <td className="num">{formatMoney(l.lineItemCost, currency)}</td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <CostRow label="Item subtotal" amount={order.itemSubtotal} currency={currency} />
              <CostRow label="Item shipping" amount={order.itemShipping} currency={currency} />
              <CostRow label="Delivery fee" amount={order.deliveryFee} currency={currency} />
              <CostRow label="Order fee" amount={order.orderFee} currency={currency} />
              <CostRow
                label={order.couponCode ? `Coupon ${order.couponCode}` : 'Coupon'}
                amount={order.discount === 0 ? 0 : -order.discount}
                currency={currency}
              />
              <tr className="total-row">
                <td colSpan={4}>Order total</td>
                <td className="num">{formatMoney(order.total, currency)}</td>
              </tr>
            </tfoot>
          </table>
          {order.notes.length > 0 && (
            <ul className="notes">
              {order.notes.map((n) => (
                <li key={n}>{n}</li>
              ))}
            </ul>
          )}
        </div>
      ))}
    </div>
  )
}

function CostRow({ label, amount, currency }: { label: string; amount: number; currency: string }) {
  if (amount === 0) return null
  return (
    <tr>
      <td colSpan={4} className="muted">
        {label}
      </td>
      <td className="num">{formatMoney(amount, currency)}</td>
    </tr>
  )
}
