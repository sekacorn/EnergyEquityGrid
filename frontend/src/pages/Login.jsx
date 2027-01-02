import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { API_BASE_AUTH } from '../config'
import { apiRequest, getErrorMessage } from '../utils/apiClient'

function Login({ onLogin }) {
  const navigate = useNavigate()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [challenge, setChallenge] = useState(null)
  const [code, setCode] = useState('')
  const usernameField = useRef(null)
  const passwordField = useRef(null)
  const [missingField, setMissingField] = useState(null)
  const codeField = useRef(null)
  const pending = useRef(null)
  const [loading, setLoading] = useState(false)
  const [errorMessage, setErrorMessage] = useState('')

  useEffect(() => {
    if (challenge) {
      codeField.current?.focus()
    } else {
      usernameField.current?.focus()
    }
  }, [challenge])

  useEffect(() => () => pending.current?.abort(), [])

  const restart = (message = '') => {
    setChallenge(null)
    setPassword('')
    setCode('')
    setErrorMessage(message)
  }

  const handleSubmit = async (event) => {
    event.preventDefault()
    if (pending.current) return
    if (!challenge && (!username.trim() || !password)) {
      const missingUser = !username.trim()
      setErrorMessage(missingUser ? 'Enter your username.' : 'Enter your password.')
      setMissingField(missingUser ? 'username' : 'password')
      const field = missingUser ? usernameField : passwordField
      field.current.focus()
      return
    }
    if (challenge && !/^\d{6}$/.test(code)) {
      setErrorMessage('Enter the six digits from your authenticator app.')
      codeField.current?.focus()
      return
    }
    setMissingField(null)
    const controller = new AbortController()
    pending.current = controller
    setLoading(true)
    setErrorMessage('')

    try {
      const path = challenge ? 'mfa/verify' : 'login'
      const response = await apiRequest(`${API_BASE_AUTH}/api/auth/${path}`, {
        method: 'POST',
        signal: controller.signal,
        body: challenge ? { ...challenge, code } : { username, password }
      })
      if (controller.signal.aborted) return

      if (challenge && response?.challengeExpired) {
        restart('Verification expired. Sign in again to request a new code.')
        return
      }
      if (response?.requiresMfa) {
        if (challenge || response.success !== true || !Number.isSafeInteger(response.userId)
          || typeof response.challengeId !== 'string' || !response.challengeId.trim()) {
          restart('Verification could not start. Please sign in again.')
          return
        }
        // Keep the short-lived challenge in this form only, never in browser storage.
        setPassword('')
        setChallenge({ userId: response.userId, challengeId: response.challengeId })
        return
      }
      if (response?.success !== true || !response.user?.username || !Number.isSafeInteger(response.user.id)
        || typeof response.token !== 'string' || !response.token.trim()
        || (challenge && response.user.id !== challenge.userId)) {
        if (challenge) {
          setErrorMessage('Verification failed. Check your code and try again.')
          setCode('')
          codeField.current?.focus()
        } else {
          setErrorMessage('Sign-in failed. Check your credentials and try again.')
        }
        return
      }
      onLogin(response.user, response.token)
      navigate('/', { replace: true })
    } catch (error) {
      if (!controller.signal.aborted) {
        setErrorMessage(getErrorMessage(error, 'Unable to sign in.'))
        codeField.current?.focus()
      }
    } finally {
      pending.current = null
      if (!controller.signal.aborted) setLoading(false)
    }
  }

  return (
    <div className="bg-white rounded-xl shadow p-8 max-w-md mx-auto">
      <h1 className="text-2xl font-bold mb-4">{challenge ? 'Verify your sign-in' : 'Login'}</h1>
      <p className="text-slate-600 mb-6">
        Use your organization’s account. Sign out before leaving a shared device.
      </p>

      <form onSubmit={handleSubmit} className="space-y-4" noValidate>
        {challenge ? (
          <div>
            <label htmlFor="login-code" className="block text-sm font-medium text-slate-700 mb-2">
              Verification code
            </label>
            <p id="code-help" className="text-sm text-slate-700 mb-2">
              Enter the six digits from your authenticator app.
            </p>
            <input
              ref={codeField}
              id="login-code"
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              required
              value={code}
              readOnly={loading}
              onChange={event => setCode(event.target.value.trim())}
              aria-invalid={Boolean(errorMessage)}
              aria-describedby={errorMessage ? 'code-help login-error' : 'code-help'}
              className="w-full px-3 py-2 border border-slate-500 rounded-md focus:ring-2 focus:ring-emerald-700"
            />
          </div>
        ) : (
          <>
            <div>
              <label htmlFor="login-username" className="block text-sm font-medium text-slate-700 mb-2">
                Username
              </label>
              <input
                id="login-username"
                required
                aria-invalid={missingField === 'username'}
                ref={usernameField}
                readOnly={loading}
                type="text"
                value={username}
                onChange={event => {
                  setUsername(event.target.value)
                  if (missingField === 'username') {
                    setMissingField(null)
                    setErrorMessage('')
                  }
                }}
                autoComplete="username"
                aria-describedby={errorMessage && (!missingField || missingField === 'username') ? 'login-error' : undefined}
                className="w-full px-3 py-2 border border-slate-300 rounded-md focus:outline-none focus:ring-2 focus:ring-emerald-700"
              />
            </div>

            <div>
              <label htmlFor="login-password" className="block text-sm font-medium text-slate-700 mb-2">
                Password
              </label>
              <input
                id="login-password"
                ref={passwordField}
                required
                aria-invalid={missingField === 'password'}
                readOnly={loading}
                type="password"
                value={password}
                onChange={event => {
                  setPassword(event.target.value)
                  if (missingField === 'password') {
                    setMissingField(null)
                    setErrorMessage('')
                  }
                }}
                autoComplete="current-password"
                aria-describedby={errorMessage && (!missingField || missingField === 'password') ? 'login-error' : undefined}
                className="w-full px-3 py-2 border border-slate-300 rounded-md focus:outline-none focus:ring-2 focus:ring-emerald-700"
              />
            </div>
          </>
        )}
        {errorMessage && (
          <div
            id="login-error"
            role="alert"
            className="rounded-md border border-red-200 bg-red-50 px-3 py-2 text-sm text-red-700"
          >
            {errorMessage}
          </div>
        )}

        <button
          type="submit"
          disabled={loading}
          className={`w-full py-3 px-4 rounded-md font-semibold text-white ${
            loading ? 'bg-slate-600 cursor-not-allowed' : 'bg-emerald-700 hover:bg-emerald-800'
          }`}
        >
          {loading ? 'Signing In...' : challenge ? 'Verify code' : 'Sign In'}
        </button>
        {challenge && (
          <button type="button" disabled={loading} onClick={() => restart()}
            className="w-full py-2 text-emerald-800 underline">
            Back to sign in
          </button>
        )}
      </form>
    </div>
  )
}

export default Login
