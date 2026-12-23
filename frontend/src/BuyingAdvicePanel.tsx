import { useEffect, useState } from 'react'
import { fetchBuyingAdvice, formatDate, formatMoney, type BuyingAdvice } from './api'

const HEADLINES = { BUY_NOW: 'Good time to buy', WAIT: 'Better wait if you can', USUAL_PRICE: 'About the usual price' }

/** Buy now or wait. The rest of the page works without it, so a failure is one quiet line. */
export function BuyingAdvicePanel({ productId, currency }: { productId: number; currency: string | null }) {
  const [advice, setAdvice] = useState<BuyingAdvice | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    fetchBuyingAdvice(productId, controller.signal)
      .then((data) => {
        setAdvice(data)
        setFailed(false)
      })
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setFailed(true)
      })
    return () => controller.abort()
  }, [productId])

  if (failed) return <p className="muted">The buying advice could not be loaded.</p>
  // The page already says when no store has a current price.
  if (!advice || advice.verdict === 'NO_CURRENT_PRICE') return null
  if (advice.verdict === 'NOT_ENOUGH_HISTORY')
    return <p className="muted">Too few past prices to say whether this is a good time to buy.</p>

  const { verdict, usualPrice, percentFromUsual, lowest, lowestOn, daysCompared, cheaperDays } = advice
  const percent = Math.round(Math.abs(percentFromUsual ?? 0))
  return (
    <div className={`advice advice-${verdict.toLowerCase()}`}>
      <h2>{HEADLINES[verdict]}</h2>
      <p>
        {verdict === 'USUAL_PRICE'
          ? `The usual price is ${formatMoney(usualPrice, currency)}. `
          : `${percent}% ${verdict === 'WAIT' ? 'above' : 'below'} the usual ${formatMoney(usualPrice, currency)}. `}
        {cheaperDays === 0
          ? `It was not cheaper on any of the last ${daysCompared} days with prices.`
          : `It was cheaper on ${cheaperDays} of the last ${daysCompared} days with prices, at best ${formatMoney(lowest, currency)}${lowestOn ? ` on ${formatDate(`${lowestOn}T00:00`)}` : ''}.`}
      </p>
      <p className="muted">Based on past prices only. Nobody knows the next one.</p>
    </div>
  )
}
