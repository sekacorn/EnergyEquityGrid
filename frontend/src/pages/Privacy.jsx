import { useRef, useState } from 'react'
import { API_BASE_AUTH } from '../config'
import { apiRequest } from '../utils/apiClient'

const notice = import.meta.env.VITE_PRIVACY_NOTICE_URL
const choices = [
  ['marketing', 'consentMarketing', 'Marketing communications'],
  ['analytics', 'consentAnalytics', 'Usage analytics']
]

function Privacy({ user, onDeleted }) {
  const [userData, setUserData] = useState(null)
  const [loading, setLoading] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [confirming, setConfirming] = useState(false)
  const trigger = useRef(null)
  const userId = user?.id

  function cancelDelete() {
    setConfirming(false)
    trigger.current?.focus()
  }

  async function request(action, body) {
    if (!userId || loading) return
    setLoading(true)
    setError('')
    setMessage('Processing your request…')
    try {
      const options = action === 'access' || action === 'export'
        ? { cache: 'no-store' }
        : { method: 'POST', body }
      const result = await apiRequest(
        `${API_BASE_AUTH}/api/auth/gdpr/${action}/${encodeURIComponent(userId)}`, options
      )
      if (!result.success) throw new Error()
      if (action === 'access') {
        if (!result.data || String(result.data.id) !== String(userId)) throw new Error()
        setUserData(result.data)
        setMessage('Account details and saved preferences loaded.')
      } else if (action === 'consent') {
        const field = choices.find(([type]) => type === body.consentType)[1]
        setUserData(previous => ({ ...previous, [field]: body.granted === 'true', consentHistory: null }))
        setMessage('Preference saved. Select View My Data to refresh your consent history.')
      } else if (action === 'export') {
        if (!result.data || String(result.data.id) !== String(userId)) throw new Error()
        const blob = new Blob([JSON.stringify(result.data, null, 2)], { type: 'application/json' })
        const link = document.createElement('a')
        link.href = URL.createObjectURL(blob)
        link.download = 'energyequitygrid-account.json'
        link.click()
        URL.revokeObjectURL(link.href)
        setMessage('Download requested. Store the file privately.')
      } else {
        setUserData(null)
        setConfirming(false)
        setMessage('Deletion requested. This account is now disabled.')
        onDeleted()
      }
    } catch {
      setMessage('')
      setError('Could not confirm your request. Check your connection and sign in again if needed.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="space-y-8">
      <section className="bg-white rounded-xl shadow p-6 space-y-4">
        <h1 className="text-3xl font-bold">Privacy and data rights</h1>
        <p>
          The organization running this installation should tell you who controls the data,
          how to contact them privately, the purposes and lawful bases, recipients, transfers,
          security measures and retention periods that apply to you.
        </p>
        {notice && /^https:\/\//i.test(notice)
          ? <a href={notice} className="block underline">Read your organization’s privacy notice</a>
          : <p>Ask the operator for its privacy notice before entering personal information.</p>}
        <h2 className="text-xl font-semibold">What this app stores</h2>
        <p>
          Signing in stores your account details and access token in this browser. Sign out on shared devices.
          Account, consent, session and security records support access and administration.
          Energy uploads, community locations and collaboration notes may identify people. Use synthetic data in demos.
        </p>
        <h2 className="text-xl font-semibold">Retention and requests</h2>
        <p>
          The account service schedules daily cleanup of expired sessions after 90 days, audit entries after two years
          and eligible accounts after a 30-day deletion grace period. Confirm the schedule with the operator.
          Uploaded datasets, collaboration records, audit entries and backups need separate review.
        </p>
        <p>
          Contact the organization for access, correction, export, restriction, objection, consent withdrawal or erasure
          across all services. You can also contact the relevant data protection authority about a complaint.
        </p>
      </section>

      <section className="bg-white rounded-xl shadow p-6 space-y-4" aria-labelledby="rights-title">
        <h2 id="rights-title" className="text-2xl font-bold">Your Data Rights</h2>
        <p role="status">{message}</p>
        <p role="alert" className="text-red-800">{error}</p>
        {!userId ? <p>Log in to review your account and consent preferences.</p> : <>
          <p>View or download your account details and consent history. Select View My Data to load your saved preferences.</p>
          <div className="flex flex-wrap gap-3">
            <button type="button" className="p-3 border border-slate-500 rounded-lg"
              aria-disabled={loading} onClick={() => request('access')}>View My Data</button>
            <button type="button" className="p-3 border border-slate-500 rounded-lg"
              aria-disabled={loading} onClick={() => request('export')}>Export My Data (JSON)</button>
            <button type="button" ref={trigger} className="p-3 text-red-800 border border-red-700 rounded-lg"
              disabled={loading && !confirming} aria-expanded={confirming}
              onClick={() => setConfirming(true)}>Delete My Data</button>
          </div>
          {confirming && (
            <fieldset className="p-4 bg-red-50 rounded-lg"
              onKeyDown={event => { if (event.key === 'Escape' && !loading) cancelDelete() }}>
              <legend className="font-bold text-red-800">Confirm account deletion</legend>
              <p id="deletion-effect">
                This disables sign-in immediately. Account deletion becomes eligible after 30 days.
                Contact the operator separately about uploaded data or records held elsewhere.
              </p>
              <div className="flex flex-wrap gap-3 mt-4">
                <button type="button" autoFocus aria-describedby="deletion-effect"
                  className="px-4 py-2 border border-slate-500 rounded-md"
                  aria-disabled={loading} onClick={() => !loading && cancelDelete()}>Cancel</button>
                <button type="button" className="px-4 py-2 text-white bg-red-800 rounded-md"
                  aria-disabled={loading} onClick={() => request('delete')}>Confirm deletion request</button>
              </div>
            </fieldset>
          )}
          {userData && (
            <fieldset>
              <legend className="font-bold">Optional consent</legend>
              {choices.map(([type, field, label]) => (
                <div key={type} className="py-2">
                  <button type="button" aria-pressed={Boolean(userData[field])} aria-disabled={loading}
                    onClick={() => request('consent', { consentType: type, granted: String(!userData[field]) })}
                    className="px-3 py-2 border border-slate-500 rounded-md">
                    {label}
                  </button>
                  <span className="ml-2">{userData[field] ? 'Granted' : 'Not granted'}</span>
                </div>
              ))}
            </fieldset>
          )}
        </>}
      </section>

      {userId && userData && (
      <div className="bg-white rounded-xl shadow p-6">
        <h2 className="text-2xl font-bold mb-4">Your Personal Data</h2>
        <div role="region" aria-label="Account data" tabIndex={0} className="overflow-x-auto">
          <table className="min-w-full text-sm">
            <caption className="sr-only">Personal data held for your account</caption>
            <thead>
              <tr className="text-left border-b border-slate-200">
                <th scope="col" className="py-2 pr-4 font-semibold">Field</th>
                <th scope="col" className="py-2 pr-4 font-semibold">Value</th>
              </tr>
            </thead>
            <tbody>
              {Object.entries(userData)
                .filter(([key]) => key !== 'consentHistory')
                .map(([key, value]) => (
                  <tr key={key} className="border-b border-slate-100">
                    <td className="py-2 pr-4 font-medium text-slate-700">{key}</td>
                    <td className="py-2 pr-4 text-slate-600">
                      {value === null ? '—' : typeof value === 'object' ? JSON.stringify(value) : String(value)}
                    </td>
                  </tr>
                ))}
            </tbody>
          </table>
        </div>

        {userData.consentHistory && userData.consentHistory.length > 0 && (
          <div role="region" aria-label="Consent history" tabIndex={0} className="mt-6 overflow-x-auto">
            <h3 className="font-semibold mb-2">Consent History</h3>
            <table className="min-w-full text-sm">
              <caption className="sr-only">History of consent changes</caption>
              <thead>
                <tr className="text-left border-b border-slate-200">
                  <th scope="col" className="py-2 pr-4">Type</th>
                  <th scope="col" className="py-2 pr-4">Status</th>
                  <th scope="col" className="py-2 pr-4">Date</th>
                </tr>
              </thead>
              <tbody>
                {userData.consentHistory.map((entry, idx) => (
                  <tr key={idx} className="border-b border-slate-100">
                    <td className="py-2 pr-4">{entry.consentType}</td>
                    <td className="py-2 pr-4">
                      <span className={`px-2 py-1 rounded-full text-xs font-medium ${
                        entry.granted ? 'bg-emerald-100 text-emerald-800' : 'bg-red-100 text-red-800'
                      }`}>
                        {entry.granted ? 'Granted' : 'Revoked'}
                      </span>
                    </td>
                    <td className="py-2 pr-4 text-slate-600">
                      {new Date(entry.createdAt).toLocaleString()}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      )}
    </div>
  )
}

export default Privacy
