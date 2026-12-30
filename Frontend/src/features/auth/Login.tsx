import { useState } from 'react'
import { authApi } from '../../lib/api'
import { session } from '../../lib/session'

export function Login({ onAuthenticated, initialMode = 'login' }: { onAuthenticated: (created?: boolean) => void; initialMode?: 'login' | 'register' }) {
  const [mode, setMode] = useState<'login' | 'register'>(initialMode)
  const [username, setUsername] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string>()
  const [loading, setLoading] = useState(false)
  const submit = async (event: React.FormEvent) => {
    event.preventDefault(); setError(undefined)
    try {
      setLoading(true)
      const next = mode === 'register'
        ? await authApi.register(username, email, password)
        : await authApi.login(username, password)
      session.setAuth(next.accessToken, next.username, next.userId)
      onAuthenticated(mode === 'register')
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Authentication failed.')
    } finally { setLoading(false) }
  }
  return <form className="form-card auth-card" onSubmit={submit}>
    <p className="eyebrow">{mode === 'register' ? 'CREATE ACCOUNT' : 'SIGN IN'}</p>
    <h2>{mode === 'register' ? 'Create your JARK account' : 'Sign in to JARK'}</h2>
    <p className="muted">Authentication is issued by the JARK API. GitHub repository access is authorised separately by URL after you sign in.</p>
    <label>Username<input required autoComplete="username" value={username} onChange={(event) => setUsername(event.target.value)} /></label>
    {mode === 'register' && <label>Email<input required type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} /></label>}
    <label>Password<input required type="password" autoComplete={mode === 'register' ? 'new-password' : 'current-password'} minLength={mode === 'register' ? 12 : undefined} value={password} onChange={(event) => setPassword(event.target.value)} /></label>
    {mode === 'register' && <p className="muted">Password must be at least 12 characters.</p>}
    <button className="button primary" disabled={loading}>{loading ? 'Please wait…' : mode === 'register' ? 'Sign up' : 'Sign in'}</button>
    <button className="text-button" type="button" onClick={() => { setMode(mode === 'register' ? 'login' : 'register'); setError(undefined) }}>
      {mode === 'register' ? 'Already have an account? Sign in' : "Don't have an account? Sign up"}
    </button>
    {error && <p className="notice" role="alert">{error}</p>}
  </form>
}
