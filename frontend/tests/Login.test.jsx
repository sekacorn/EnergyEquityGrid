import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import Login from '../src/pages/Login'

const challenge = { success: true, requiresMfa: true, userId: 17, challengeId: 'temporary' }
const session = { success: true, user: { id: 17, username: 'staff' }, token: 'issued' }
const reply = body => ({ ok: true, headers: { get: () => 'application/json' }, json: async () => body })
const input = (field, value) => fireEvent.change(field, { target: { value } })
const submitCode = (field, value) => {
  input(field, value)
  fireEvent.submit(field.form)
}

function signIn(...responses) {
  const fetch = vi.fn()
  responses.forEach(response => fetch.mockResolvedValueOnce(reply(response)))
  vi.stubGlobal('fetch', fetch)
  const onLogin = vi.fn()
  render(
    <MemoryRouter initialEntries={['/login']}>
      <Routes>
        <Route path="/login" element={<Login onLogin={onLogin} />} />
        <Route path="/" element={<h1>Home</h1>} />
      </Routes>
    </MemoryRouter>
  )
  input(screen.getByLabelText('Username'), 'staff')
  input(screen.getByLabelText('Password'), 'synthetic')
  fireEvent.click(screen.getByRole('button', { name: 'Sign In' }))
  return { fetch, onLogin }
}

afterEach(() => {
  cleanup()
  localStorage.clear()
  vi.unstubAllGlobals()
})

it('allows users without MFA to sign in directly', async () => {
  const { onLogin } = signIn(session)
  await screen.findByText('Home')
  expect(onLogin).toHaveBeenCalledWith(session.user, session.token)
})

it('keeps the challenge through an invalid code and accepts a six-digit retry with a leading zero', async () => {
  const { fetch, onLogin } = signIn(challenge, { success: false }, session)
  const code = await screen.findByLabelText('Verification code')
  expect(document.activeElement).toBe(code)
  expect(screen.queryByLabelText('Password')).toBeNull()
  expect(localStorage.getItem('token')).toBeNull()
  expect(localStorage.getItem('challengeId')).toBeNull()
  submitCode(code, '123456')
  expect((await screen.findByRole('alert')).textContent).toMatch(/check your code/i)
  expect(code.value).toBe('')
  expect(document.activeElement).toBe(code)
  expect(onLogin).not.toHaveBeenCalled()
  submitCode(code, '012345')
  await screen.findByText('Home')
  expect(fetch.mock.calls[2][0]).toMatch(/\/api\/auth\/mfa\/verify$/)
  expect(JSON.parse(fetch.mock.calls[2][1].body)).toEqual({
    userId: 17, challengeId: 'temporary', code: '012345'
  })
  expect(onLogin).toHaveBeenCalledExactlyOnceWith(session.user, session.token)
})

it('rejects malformed codes locally and can cancel without storing credentials', async () => {
  const { fetch, onLogin } = signIn(challenge)
  const code = await screen.findByLabelText('Verification code')
  submitCode(code, 'xyz')
  expect(screen.getByRole('alert').textContent).toMatch(/six digits/)
  expect(fetch).toHaveBeenCalledTimes(1)
  fireEvent.click(screen.getByRole('button', { name: 'Back to sign in' }))
  expect(document.activeElement).toBe(screen.getByLabelText('Username'))
  expect(screen.getByLabelText('Password').value).toBe('')
  expect(onLogin).not.toHaveBeenCalled()
})

it('requires a fresh password after an expired challenge', async () => {
  const { onLogin } = signIn(challenge, { success: false, challengeExpired: true })
  submitCode(await screen.findByLabelText('Verification code'), '123456')
  expect((await screen.findByRole('alert')).textContent).toMatch(/expired/)
  expect(screen.getByLabelText('Password').value).toBe('')
  expect(screen.queryByLabelText('Verification code')).toBeNull()
  expect(onLogin).not.toHaveBeenCalled()
})

it('never signs in on an incomplete challenge or a mismatched verification response', async () => {
  const first = signIn({ ...session, requiresMfa: true })
  expect((await screen.findByRole('alert')).textContent).toMatch(/could not start/)
  expect(first.onLogin).not.toHaveBeenCalled()
  cleanup()
  const second = signIn(challenge, { ...session, user: { id: 18, username: 'other' } })
  submitCode(await screen.findByLabelText('Verification code'), '012345')
  await screen.findByRole('alert')
  expect(second.onLogin).not.toHaveBeenCalled()
})
