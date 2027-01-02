import { afterEach, expect, it, vi } from 'vitest'
import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import Analyze from '../src/pages/Analyze'

const estimate = demonstration => ({
  demonstration,
  predicted_demand: 100,
  confidence_score: 0.95,
  recommended_solutions: [{
    solution_type: 'solar',
    description: 'Solar panels',
    estimated_capacity: 100,
    cost_estimate: '$100000 - $150000',
    implementation_time: '3-6 months'
  }],
  timestamp: '2026-11-03T10:00:00'
})

const submit = () => fireEvent.click(screen.getByRole('button', { name: 'Get AI Predictions' }))

function predict(fetchMock) {
  vi.stubGlobal('fetch', fetchMock)
  render(<Analyze />)
  fireEvent.change(screen.getByLabelText('Latitude'), { target: { value: '45' } })
  fireEvent.change(screen.getByLabelText('Longitude'), { target: { value: '-73' } })
  submit()
}

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

it('announces a demonstration and labels sample costs without presenting confidence', async () => {
  predict(vi.fn().mockResolvedValue(Response.json(estimate(true))))
  await screen.findByRole('region', { name: 'Demonstration only' })
  expect(screen.getByRole('status').textContent).toMatch(/Demonstration only/)
  expect(screen.getByText(/Sample energy demand/).textContent).toContain('100.00 kW')
  expect(screen.getByText('Sample cost:').parentElement.textContent).toContain('$100000')
  expect(screen.queryByText(/confidence|95\.0%/i)).toBeNull()
  expect(screen.queryByRole('heading', { name: 'Recommended Solutions' })).toBeNull()
})

it('shows model results and clears them when a retry fails', async () => {
  predict(vi.fn().mockResolvedValueOnce(Response.json(estimate(false)))
    .mockResolvedValueOnce(Response.json({}, { status: 503 })))
  await screen.findByRole('region', { name: 'Recommended Solutions' })
  expect(screen.getByText(/Confidence score/).textContent).toContain('95.0%')
  expect(screen.queryByText(/Sample cost/)).toBeNull()
  submit()
  await screen.findByText(/service hit an internal error/i)
  expect(screen.queryByText(/Predicted Energy Demand/)).toBeNull()
})

it('rejects an ambiguous estimate without the demonstration flag', async () => {
  predict(vi.fn().mockResolvedValue(Response.json(estimate(undefined))))
  await screen.findByText(/verified result type/)
  expect(screen.queryByText(/confidence|100\.00 kW/i)).toBeNull()
})

it('ignores late results after an input change and clears a visible result on the next edit', async () => {
  let resolve
  const late = new Promise(done => { resolve = done })
  predict(vi.fn().mockReturnValueOnce(late).mockResolvedValueOnce(Response.json(estimate(true))))
  fireEvent.change(screen.getByLabelText('Population'), { target: { value: '12000' } })
  submit()
  await screen.findByRole('region', { name: 'Demonstration only' })
  await act(async () => resolve(Response.json(estimate(false))))
  expect(screen.getByText('Sample cost:')).toBeTruthy()
  fireEvent.click(screen.getByLabelText('Has Grid Access'))
  expect(screen.queryByText(/Sample cost/)).toBeNull()
})
