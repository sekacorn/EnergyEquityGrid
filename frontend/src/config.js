// The deployed browser always uses the page's own gateway. Local service
// overrides are for Vite development, including the loopback mock server.
const dev = import.meta.env.DEV
export const API_BASE_SESSION = dev ? import.meta.env.VITE_API_SESSION ?? 'http://localhost:8082' : ''
export const API_BASE_INTEGRATOR = dev ? import.meta.env.VITE_API_INTEGRATOR ?? 'http://localhost:8081' : ''
export const API_BASE_AI = dev ? import.meta.env.VITE_API_AI ?? API_BASE_INTEGRATOR : ''
export const API_BASE_AUTH = dev ? import.meta.env.VITE_API_AUTH ?? API_BASE_SESSION : ''
export const API_BASE_PREDICTOR = dev ? import.meta.env.VITE_API_PREDICTOR ?? 'http://localhost:8083' : '/api/ai'
export const API_BASE_LLM = dev ? import.meta.env.VITE_API_LLM ?? 'http://localhost:8084' : '/api/ai'
export const WS_BASE_COLLAB = dev
  ? import.meta.env.VITE_WS_COLLAB ?? 'ws://localhost:8081/ws/collaborate'
  : `${window.location.protocol === 'https:' ? 'wss' : 'ws'}://${window.location.host}/ws/collaborate`

// Warn in development if critical env vars are using fallback defaults
if (import.meta.env.DEV) {
  const expected = [
    ['VITE_API_AI', import.meta.env.VITE_API_AI],
    ['VITE_API_INTEGRATOR', import.meta.env.VITE_API_INTEGRATOR],
    ['VITE_API_SESSION', import.meta.env.VITE_API_SESSION],
    ['VITE_WS_COLLAB', import.meta.env.VITE_WS_COLLAB],
  ]
  const missing = expected.filter(([, val]) => !val).map(([name]) => name)
  if (missing.length > 0) {
    console.warn(
      `[EnergyEquityGrid] Using localhost defaults for: ${missing.join(', ')}. ` +
      'Set these in .env or .env.local for non-local environments.'
    )
  }
}
