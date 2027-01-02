import { readFileSync } from 'node:fs'
import { URL as FileURL } from 'node:url'
import { afterEach, expect, it, vi } from 'vitest'

afterEach(() => {
  vi.unstubAllEnvs()
  vi.unstubAllGlobals()
  vi.resetModules()
})

it.each([
  ['http://localhost:8080', 'ws://localhost:8080'],
  ['http://localhost:3000', 'ws://localhost:3000'],
  ['https://example.invalid', 'wss://example.invalid'],
])('keeps login, prediction, upload and collaboration on %s', async (origin, socketOrigin) => {
  vi.stubEnv('DEV', false)
  vi.stubEnv('VITE_API_AUTH', 'http://localhost:8082')
  vi.stubEnv('VITE_API_AI', 'http://localhost:8081')
  vi.stubGlobal('window', { location: new URL(origin) })
  const config = await import('../src/config')
  expect(`${config.API_BASE_AUTH}/api/auth/login`).toBe('/api/auth/login')
  expect(`${config.API_BASE_AI}/api/ai/predict`).toBe('/api/ai/predict')
  expect(`${config.API_BASE_INTEGRATOR}/api/data/upload/energy`).toBe('/api/data/upload/energy')
  expect(config.WS_BASE_COLLAB).toBe(`${socketOrigin}/ws/collaborate`)
})

it('keeps direct development defaults and supports the local mock server', async () => {
  vi.stubEnv('DEV', true)
  vi.stubEnv('VITE_API_SESSION', undefined)
  vi.stubEnv('VITE_API_AUTH', undefined)
  vi.stubEnv('VITE_API_AI', 'http://127.0.0.1:8090')
  const config = await import('../src/config')
  expect(config.API_BASE_AUTH).toBe('http://localhost:8082')
  expect(config.API_BASE_AI).toBe('http://127.0.0.1:8090')
})

it('publishes both ports through the gateway and preserves the request URI and host', () => {
  const read = path => readFileSync(new FileURL(path, import.meta.url), 'utf8')
  const compose = read('../../docker-compose.yml')
  const gateway = compose.split('\n  nginx:')[1]
  for (const port of [3000, 8080]) {
    expect(gateway).toContain(`127.0.0.1:${port}:80`)
  }
  const nginx = read('../../infra/nginx/default.conf')
  expect(nginx).toContain("connect-src 'self' ws: wss:;")
  for (const [path, service] of [
    ['/api/auth/', 'user-session:8082'],
    ['/api/ai/', 'energy-integrator:8081'],
    ['~ ^/api/(data|collaboration)/', 'energy-integrator:8081'],
    ['/ws/collaborate', 'energy-integrator:8081'],
  ]) {
    const block = nginx.split(`location ${path} {`)[1].split('}')[0]
    expect(nginx).toContain(`server ${service};`)
    expect(block).toContain(`proxy_pass http://${service.split(':')[0]};`)
    expect(block).toContain('proxy_set_header Host $http_host;')
  }
})
