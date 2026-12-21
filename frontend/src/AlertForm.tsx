import { useState, type FormEvent } from 'react'
import { createAlert, formatMoney, type AlertCondition } from './api'

/** Sets a price alert on the product being viewed. */
export function AlertForm({
  productId,
  currency,
  onCreated,
}: {
  productId: number
  currency: string | null
  onCreated: () => void
}) {
  const [condition, setCondition] = useState<AlertCondition>('PRICE_BELOW')
  const [threshold, setThreshold] = useState('')
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<{ ok: boolean; message: string } | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setResult(null)
    try {
      const alert = await createAlert(productId, condition, Number(threshold))
      const target = formatMoney(alert.targetPrice, alert.currency)
      setResult({
        ok: true,
        message: alert.triggered
          ? `The price is already at or below ${target}. See Price alerts.`
          : `Alert set. You will be notified in Price alerts at ${target} or less.`,
      })
      setThreshold('')
      onCreated()
    } catch (e) {
      setResult({ ok: false, message: (e as Error).message })
    } finally {
      setBusy(false)
    }
  }

  return (
    <section>
      <h3>Price alert</h3>
      <form className="alert-form" onSubmit={submit}>
        <select
          aria-label="Alert condition"
          value={condition}
          onChange={(e) => setCondition(e.target.value as AlertCondition)}
        >
          <option value="PRICE_BELOW">Price at or below{currency ? ` (${currency})` : ''}</option>
          <option value="PERCENT_DROP">Drops by percent</option>
        </select>
        <input
          aria-label="Alert threshold"
          type="number"
          required
          min="0.01"
          max={condition === 'PERCENT_DROP' ? '99.99' : undefined}
          step="0.01"
          value={threshold}
          onChange={(e) => setThreshold(e.target.value)}
        />
        <button type="submit" disabled={busy}>
          Set alert
        </button>
      </form>
      {result && (
        <p className={result.ok ? 'status' : 'status error'} role={result.ok ? 'status' : 'alert'}>
          {result.message}
        </p>
      )}
    </section>
  )
}
