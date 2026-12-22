import { useEffect, useState } from 'react'
import { fetchFollowed, setFollowed } from './api'

/** Follow or unfollow the product being viewed. */
export function FollowButton({ productId, onChanged }: { productId: number; onChanged?: () => void }) {
  const [following, setFollowing] = useState<boolean | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const controller = new AbortController()
    fetchFollowed(controller.signal)
      .then((all) => setFollowing(all.some((p) => p.productId === productId)))
      .catch((e: Error) => {
        if (e.name !== 'AbortError') setError(e.message)
      })
    return () => controller.abort()
  }, [productId])

  async function toggle() {
    setBusy(true)
    setError(null)
    try {
      await setFollowed(productId, !following)
      setFollowing(!following)
      onChanged?.()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div>
      {following !== null && (
        <button type="button" className={following ? 'secondary' : undefined} disabled={busy} onClick={toggle}>
          {following ? 'Unfollow' : 'Follow'}
        </button>
      )}
      {error && (
        <span className="error" role="alert">
          {error}
        </span>
      )}
    </div>
  )
}
