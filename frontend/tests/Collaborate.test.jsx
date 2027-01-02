import { afterEach, expect, it, vi } from 'vitest'
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import Collaborate from '../src/pages/Collaborate'
import { WS_BASE_COLLAB } from '../src/config'

const reply = ticket => ({
  ok: true, headers: { get: () => 'application/json' },
  json: async () => ({ ticket, expiresInSeconds: 30 })
})

function setup(fetch) {
  const sockets = []
  class Socket {
    static OPEN = 1
    readyState = 1
    send = vi.fn()
    close = vi.fn()
    protocol = 'eeg.v1'
    constructor(url, protocols) {
      this.url = url
      this.protocols = protocols
      sockets.push(this)
    }
  }
  vi.stubGlobal('WebSocket', Socket)
  vi.stubGlobal('fetch', fetch)
  localStorage.setItem('token', 'sample-session')
  render(<Collaborate user={{ id: 1, username: 'private' }} />)
  fireEvent.click(screen.getByRole('button', { name: 'Join Session' }))
  return sockets
}

afterEach(() => {
  cleanup()
  localStorage.clear()
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

it('uses a fresh ticket per connection and sends no caller identity', async () => {
  vi.useFakeTimers()
  const fetch = vi.fn()
    .mockResolvedValueOnce(reply('a'.repeat(43)))
    .mockResolvedValueOnce(reply('b'.repeat(43)))
  const sockets = setup(fetch)
  await act(async () => {})
  const [url, options] = fetch.mock.calls[0]
  expect(url.endsWith('/api/collaboration/tickets')).toBe(true)
  expect(options.method).toBe('POST')
  expect(options.headers.Authorization).toBe('Bearer sample-session')
  const first = sockets[0]
  expect(first.url).toBe(WS_BASE_COLLAB)
  expect(first.protocols).toEqual(['eeg.v1', 'ticket.' + 'a'.repeat(43)])
  act(() => first.onopen())
  expect(JSON.parse(first.send.mock.calls[0][0])).toEqual({ type: 'join', room: 'community-planning' })
  act(() => first.onmessage({ data: JSON.stringify({ type: 'state', room: 'community-planning' }) }))
  expect(screen.getByLabelText('Add update').disabled).toBe(false)
  act(() => first.onclose({ code: 1006 }))
  await act(async () => { await vi.advanceTimersByTimeAsync(1000) })
  expect(sockets[1].protocols).toEqual(['eeg.v1', 'ticket.' + 'b'.repeat(43)])
  act(() => sockets[1].onclose({ code: 1006 }))
  fireEvent.click(screen.getByRole('button', { name: 'Leave' }))
  await act(async () => { await vi.advanceTimersByTimeAsync(30000) })
  expect(fetch).toHaveBeenCalledTimes(2)
})

it('cancels pending access when leaving and ignores late responses', async () => {
  let resolve
  const fetch = vi.fn(() => new Promise(done => { resolve = done }))
  const sockets = setup(fetch)
  fireEvent.click(screen.getByRole('button', { name: 'Leave' }))
  expect(fetch.mock.calls[0][1].signal.aborted).toBe(true)
  await act(async () => { resolve(reply('a'.repeat(43))) })
  expect(sockets).toHaveLength(0)
})

it('announces denied access and opens no socket', async () => {
  const sockets = setup(vi.fn().mockResolvedValue({ ...reply('private'), ok: false, status: 403 }))
  expect((await screen.findByRole('alert')).textContent).toMatch(/sign in again/i)
  expect(sockets).toHaveLength(0)
})

it('requires the expected protocol before sending a join frame', async () => {
  const sockets = setup(vi.fn().mockResolvedValue(reply('a'.repeat(43))))
  await act(async () => {})
  sockets[0].protocol = ''
  act(() => sockets[0].onopen())
  expect(sockets[0].send).not.toHaveBeenCalled()
  expect(sockets[0].close).toHaveBeenCalledOnce()
  expect(screen.getByRole('alert').textContent).toMatch(/protocol/i)
})
