import { useState } from 'react'
import { startDemo, type User } from './api'

/** Opens a private demo account; nothing to fill in. */
export function DemoButton({ onStarted, secondary }: { onStarted: (user: User) => void; secondary?: boolean }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function start() {
    setBusy(true)
    setError(null)
    try {
      onStarted(await startDemo())
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <>
      <button type="button" className={secondary ? 'secondary' : undefined} disabled={busy} onClick={start}>
        {busy ? 'Preparing your demo…' : 'Try the demo'}
      </button>
      {error && (
        <span className="error" role="alert">
          {error}
        </span>
      )}
    </>
  )
}
