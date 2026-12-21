import type { Freshness } from './api'

const LABEL: Record<Freshness, string> = { FRESH: 'fresh', AGING: 'aging', STALE: 'stale' }
const HINT: Record<Freshness, string> = {
  FRESH: 'Observed in the last 24 hours',
  AGING: 'Observed 1 to 7 days ago',
  STALE: 'Observed more than 7 days ago; may no longer be the current price',
}

export function FreshnessBadge({ freshness }: { freshness: Freshness }) {
  return (
    <span className={`badge fresh-${freshness.toLowerCase()}`} title={HINT[freshness]}>
      {LABEL[freshness]}
    </span>
  )
}
