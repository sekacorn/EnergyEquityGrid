import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import Privacy from '../src/pages/Privacy'
import { apiRequest } from '../src/utils/apiClient'

vi.mock('../src/utils/apiClient', () => ({ apiRequest: vi.fn() }))
const user = { id: 17 }
const button = name => screen.getByRole('button', { name })

afterEach(() => {
  cleanup()
  vi.resetAllMocks()
})

it('starts deletion on Cancel and restores focus on Escape without a request', () => {
  render(<Privacy user={user} />)
  const trigger = button('Delete My Data')
  fireEvent.click(trigger)
  expect(document.activeElement).toBe(button('Cancel'))
  fireEvent.keyDown(button('Cancel'), { key: 'Escape' })
  expect(document.activeElement).toBe(trigger)
  expect(apiRequest).not.toHaveBeenCalled()
})

it('ends the local session only after confirmed account deactivation', async () => {
  const onDeleted = vi.fn()
  render(<Privacy user={user} onDeleted={onDeleted} />)
  apiRequest.mockResolvedValueOnce({ success: false }).mockResolvedValueOnce({ success: true })
  fireEvent.click(button('Delete My Data'))
  fireEvent.click(button('Confirm deletion request'))
  await screen.findByText(/Could not confirm/)
  expect(onDeleted).not.toHaveBeenCalled()
  fireEvent.click(button('Confirm deletion request'))
  await waitFor(() => expect(onDeleted).toHaveBeenCalledTimes(1))
})

it('reads actual choices and announces a change with a stable button name', async () => {
  render(<Privacy user={user} />)
  expect(screen.queryByRole('button', { name: 'Usage analytics' })).toBeNull()
  apiRequest.mockResolvedValueOnce({ success: true, data: { id: 17, consentAnalytics: true } })
  fireEvent.click(button('View My Data'))
  const choice = await screen.findByRole('button', { name: 'Usage analytics', pressed: true })
  apiRequest.mockResolvedValueOnce({ success: true })
  fireEvent.click(choice)
  await waitFor(() => expect(screen.getByRole('status').textContent).toMatch(/Preference saved/))
  expect(button('Usage analytics').getAttribute('aria-pressed')).toBe('false')
  expect(apiRequest).toHaveBeenLastCalledWith(expect.stringMatching(/consent\/17$/),
    { method: 'POST', body: { consentType: 'analytics', granted: 'false' } })
})

it('never displays data returned for another account', async () => {
  render(<Privacy user={user} />)
  apiRequest.mockResolvedValueOnce({ success: true, data: { id: 99, username: 'unexpected' } })
  fireEvent.click(button('View My Data'))
  await screen.findByText(/Could not confirm/)
  expect(screen.queryByText('unexpected')).toBeNull()
})
