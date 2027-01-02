import { useEffect, useRef, useState } from 'react'
import { API_BASE_INTEGRATOR, WS_BASE_COLLAB } from '../config'
import { apiRequest } from '../utils/apiClient'

function Collaborate({ user }) {
  const [roomName, setRoomName] = useState('community-planning')
  const [draftUpdate, setDraftUpdate] = useState('')
  const [connectedRoom, setConnectedRoom] = useState('')
  const [participants, setParticipants] = useState([])
  const [updates, setUpdates] = useState([])
  const [connectionStatus, setConnectionStatus] = useState('disconnected')
  const [errorMessage, setErrorMessage] = useState('')

  const socketRef = useRef(null)
  const requestRef = useRef(null)

  const clearRoom = (clearDraft = true) => {
    setConnectedRoom('')
    setParticipants([])
    setUpdates([])
    if (clearDraft) setDraftUpdate('')
    setConnectionStatus('disconnected')
  }

  const disconnect = () => {
    requestRef.current?.abort()
    requestRef.current = null
    socketRef.current = null
    clearRoom()
    setErrorMessage('')
  }

  const handleJoinRoom = () => {
    disconnect()
    const room = roomName.trim()
    if (!room || room.length > 80) {
      setErrorMessage('Enter a session name of up to 80 characters.')
      return
    }
    const controller = new AbortController()
    requestRef.current = controller
    const { signal } = controller
    let timer
    let retries = 0
    signal.addEventListener('abort', () => {
      window.clearTimeout(timer)
      socketRef.current?.close()
    }, { once: true })

    const connect = async () => {
      if (signal.aborted) return
      setConnectionStatus('connecting')
      setErrorMessage('')
      let socket
      try {
        const { ticket } = await apiRequest(API_BASE_INTEGRATOR + '/api/collaboration/tickets', {
          method: 'POST', signal, cache: 'no-store', redirect: 'error'
        })
        if (signal.aborted) return
        if (typeof ticket !== 'string' || !/^[A-Za-z0-9_-]{43}$/.test(ticket)) {
          throw new Error('Invalid ticket')
        }
        socket = new WebSocket(WS_BASE_COLLAB, ['eeg.v1', 'ticket.' + ticket])
      } catch {
        if (signal.aborted) return
        clearRoom()
        setErrorMessage('Unable to verify access. Sign in again and retry joining the session.')
        return
      }
      socketRef.current = socket
      const active = () => !signal.aborted && socketRef.current === socket
      socket.onopen = () => {
        if (!active()) return
        if (socket.protocol !== 'eeg.v1') {
          disconnect()
          setErrorMessage('The session protocol could not be verified.')
          return
        }
        socket.send(JSON.stringify({ type: 'join', room }))
      }
      socket.onmessage = event => {
        if (!active()) return
        let payload
        try {
          payload = JSON.parse(event.data)
        } catch {
          return
        }
        if (payload?.type === 'error') {
          setErrorMessage('The service declined the request. Check the session name and sign-in.')
        } else if (payload?.type === 'state' && payload.room === room) {
          setConnectionStatus('connected')
          setErrorMessage('')
          retries = 0
          setConnectedRoom(room)
          setParticipants(payload.participants || [])
          setUpdates(payload.updates || [])
        }
      }
      socket.onclose = event => {
        if (!active()) return
        socketRef.current = null
        clearRoom(false)
        if (event.code === 1008 || retries >= 8) {
          setErrorMessage('Session closed. Sign in again and retry joining the session.')
          return
        }
        setErrorMessage('Connection interrupted. Reconnecting...')
        timer = window.setTimeout(connect, Math.min(30000, 1000 * 2 ** retries++))
      }
    }

    connect()
  }

  const handleSendUpdate = () => {
    if (!socketRef.current || socketRef.current.readyState !== WebSocket.OPEN || !draftUpdate.trim() || draftUpdate.trim().length > 2000) {
      return
    }

    socketRef.current.send(JSON.stringify({
      type: 'annotation',
      content: draftUpdate.trim()
    }))
    setDraftUpdate('')
  }

  useEffect(() => {
    clearRoom()
    return () => requestRef.current?.abort()
  }, [user?.id])

  const statusTone = {
    connected: 'text-emerald-700',
    connecting: 'text-amber-700',
    disconnected: 'text-slate-600'
  }[connectionStatus]

  return (
    <div className="space-y-6">
      <div className="bg-white rounded-xl shadow p-6">
        <h1 className="text-3xl font-bold mb-4">Collaboration</h1>
        <p className="text-slate-600 mb-6">
          This private session connects tabs signed in to your account. The service keeps up to
          50 updates until the last tab leaves.
        </p>

        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          <div className="lg:col-span-1 space-y-4">
            <div className="rounded-xl border border-slate-200 p-4">
              <label htmlFor="collaboration-room-name" className="block text-sm font-medium text-slate-700 mb-2">
                Session name
              </label>
              <input
                id="collaboration-room-name"
                type="text"
                value={roomName}
                maxLength={80}
                onChange={(e) => setRoomName(e.target.value)}
                aria-describedby="collaboration-connection-status"
                className="w-full px-3 py-2 border border-slate-300 rounded-md focus:outline-none focus:ring-2 focus:ring-emerald-700"
                placeholder="community-planning"
              />

              <div className="mt-4 flex gap-3">
                <button
                  type="button"
                  onClick={handleJoinRoom}
                  className="flex-1 py-2 rounded-md font-semibold text-white bg-emerald-700 hover:bg-emerald-800"
                >
                  Join Session
                </button>
                <button
                  type="button"
                  onClick={disconnect}
                  className="px-4 py-2 rounded-md font-semibold border border-slate-300 text-slate-700 hover:bg-slate-50"
                >
                  Leave
                </button>
              </div>
            </div>

            <div className="rounded-xl border border-slate-200 p-4">
              <h2 className="font-semibold mb-2">Connection</h2>
              <p id="collaboration-connection-status" aria-live="polite" className={`text-sm ${statusTone}`}>
                Status: {connectionStatus}
              </p>
              <p className="text-sm text-slate-600 mt-2">
                Signed in as {user?.username}. Your tab appears as Planner.
              </p>
              {connectedRoom && (
                <p className="text-sm text-slate-600 mt-1">
                  Active session: {connectedRoom}
                </p>
              )}
              {errorMessage && (
                <p role="alert" className="text-sm text-red-600 mt-3">{errorMessage}</p>
              )}
            </div>

            <div className="rounded-xl border border-slate-200 p-4">
              <h2 className="font-semibold mb-3">Participants</h2>
              {participants.length === 0 ? (
                <p className="text-sm text-slate-500">No active participants yet.</p>
              ) : (
                <ul className="space-y-2">
                  {participants.map((participant, index) => (
                    <li key={index} className="text-sm text-slate-700">
                      {participant}
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>

          <div className="lg:col-span-2 rounded-xl border border-slate-200 p-4">
            <div className="flex items-center justify-between mb-4">
              <h2 className="font-semibold">Private Planning Feed</h2>
              <span className="text-xs uppercase tracking-wide text-slate-500">
                Live updates
              </span>
            </div>

            <div
              className="min-h-[260px] max-h-[360px] overflow-y-auto rounded-lg bg-slate-50 p-4 space-y-3"
              role="log"
              aria-live="polite"
              aria-relevant="additions text"
              aria-busy={connectionStatus === 'connecting'}
            >
              {updates.length === 0 ? (
                <p className="text-sm text-slate-500">
                  Join a session and post the first planning note, annotation, or decision update.
                </p>
              ) : (
                updates.map((update, index) => (
                  <div key={`${update.timestamp}-${index}`} className="rounded-lg bg-white border border-slate-200 p-3">
                    <div className="flex items-center justify-between gap-3">
                      <span className="font-medium text-slate-900">{update.author}</span>
                      <span className="text-xs text-slate-500">
                        {new Date(update.timestamp).toLocaleString()}
                      </span>
                    </div>
                    <p className="mt-2 text-sm text-slate-700">{update.content}</p>
                  </div>
                ))
              )}
            </div>

            <div className="mt-4 space-y-3">
              <label htmlFor="collaboration-update" className="block text-sm font-medium text-slate-700">
                Add update
              </label>
              <textarea
                id="collaboration-update"
                value={draftUpdate}
                maxLength={2000}
                onChange={(e) => setDraftUpdate(e.target.value)}
                aria-describedby="collaboration-connection-status"
                className="w-full px-3 py-2 border border-slate-300 rounded-md h-28 focus:outline-none focus:ring-2 focus:ring-emerald-700"
                placeholder="Share an annotation, decision, blocker, or next step..."
                disabled={connectionStatus !== 'connected'}
              />
              <button
                type="button"
                onClick={handleSendUpdate}
                disabled={connectionStatus !== 'connected' || !draftUpdate.trim()}
                className={`py-2 px-4 rounded-md font-semibold text-white ${
                  connectionStatus !== 'connected' || !draftUpdate.trim()
                    ? 'bg-slate-400 cursor-not-allowed'
                    : 'bg-cyan-700 hover:bg-cyan-800'
                }`}
              >
                Send Update
              </button>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}

export default Collaborate
