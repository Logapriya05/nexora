import { useState, type FormEvent } from 'react'
import { login, register, type User } from './api'
import { DemoButton } from './DemoButton'
import logo from './assets/logo.png'

/** Log in, or create an account and log in with it. */
export function AuthPanel({ demo, onLogin }: { demo: boolean; onLogin: (user: User) => void }) {
  const [creating, setCreating] = useState(false)
  const [email, setEmail] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      if (creating) await register(email, displayName, password)
      onLogin(await login(email, password))
    } catch (err) {
      setError((err as Error).message)
      setBusy(false)
    }
  }

  return (
    <main className="auth results">
      <img src={logo} alt="NEXORA, price intelligence and shopping optimization" width="720" height="160" />
      <h1>{creating ? 'Create an account' : 'Welcome back'}</h1>
      <p className="muted">
        {creating ? 'Save shopping lists, follow products and set price alerts.' : 'Log in to see your lists, followed products and alerts.'}
      </p>
      <form onSubmit={submit}>
        <label>
          Email
          <input type="email" autoComplete="username" required maxLength={320} value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        {creating && (
          <label>
            Name
            <input autoComplete="name" required maxLength={120} value={displayName} onChange={(e) => setDisplayName(e.target.value)} />
          </label>
        )}
        <label>
          Password
          <input
            type="password"
            autoComplete={creating ? 'new-password' : 'current-password'}
            required
            minLength={creating ? 8 : undefined}
            maxLength={72}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </label>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        <button type="submit" disabled={busy}>
          {busy ? 'Please wait…' : creating ? 'Create account' : 'Log in'}
        </button>
      </form>
      <button
        type="button"
        className="link"
        onClick={() => {
          setCreating(!creating)
          setError(null)
        }}
      >
        {creating ? 'I already have an account' : 'Create an account'}
      </button>
      {demo && (
        <div className="auth-demo">
          <p className="muted">Only looking around? Use a demo account, no sign-up needed.</p>
          <DemoButton onStarted={onLogin} secondary />
        </div>
      )}
    </main>
  )
}
