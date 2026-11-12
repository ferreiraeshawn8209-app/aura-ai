import { isEquivalentLoopbackOrigin } from '../local-origin'
import { networkInterfaces } from 'node:os'

export const SUPPORTED_OLLAMA_PORTS = [11434, 11435] as const

export type SupportedOllamaPort = (typeof SUPPORTED_OLLAMA_PORTS)[number]

export function isLocalOllamaRequest(request: Request, requireOrigin = false) {
  const url = new URL(request.url)
  const host = request.headers.get('host')?.replace(/:\d+$/, '').replace(/^\[(.*)\]$/, '$1') ?? url.hostname
  const isLoopbackHost = host === 'localhost' || host === '127.0.0.1' || host === '::1'
  const origin = request.headers.get('origin')
  const fetchSite = request.headers.get('sec-fetch-site')
  const sameOrigin = origin === url.origin || isEquivalentLoopbackOrigin(request.url, origin)

  return isLoopbackHost && (requireOrigin ? sameOrigin : (!origin || sameOrigin)) && (!fetchSite || fetchSite === 'same-origin' || fetchSite === 'none')
}

export function isPrivateIpv4(value: string) {
  const octets = value.split('.').map(Number)
  if (octets.length !== 4 || octets.some((octet) => !Number.isInteger(octet) || octet < 0 || octet > 255)) return false
  return octets[0] === 10 ||
    (octets[0] === 192 && octets[1] === 168) ||
    (octets[0] === 172 && octets[1] >= 16 && octets[1] <= 31)
}

const OLLAMA_HOST_COOKIE = 'aura-ollama-lan-host'

function getPrivateLocalIpv4Addresses() {
  return Object.values(networkInterfaces())
    .flatMap((addresses) => addresses ?? [])
    .filter((address) =>
      !address.internal &&
      address.family === 'IPv4' &&
      isPrivateIpv4(address.address),
    )
    .map((address) => address.address)
}

export function getOllamaLanHost(request: Request) {
  const entry = request.headers.get('cookie')?.split(';').map((part) => part.trim())
    .find((part) => part.startsWith(`${OLLAMA_HOST_COOKIE}=`))
  const savedHost = entry
    ? (() => {
        try {
          return decodeURIComponent(entry.slice(OLLAMA_HOST_COOKIE.length + 1))
        } catch {
          return undefined
        }
      })()
    : undefined
  const localHosts = getPrivateLocalIpv4Addresses()
  if (savedHost && localHosts.includes(savedHost)) return savedHost
  return localHosts[0] ?? (savedHost && isPrivateIpv4(savedHost) ? savedHost : undefined)
}

export function createOllamaLanHostCookie(host: string) {
  const secure = process.env.NODE_ENV === 'production' ? '; Secure' : ''
  return `${OLLAMA_HOST_COOKIE}=${encodeURIComponent(host)}; Path=/api/ollama; HttpOnly; SameSite=Strict; Max-Age=86400${secure}`
}

export function parseOllamaPort(value: unknown): SupportedOllamaPort | null {
  const port = typeof value === 'number'
    ? value
    : typeof value === 'string' && /^\d+$/.test(value)
      ? Number(value)
      : NaN
  return SUPPORTED_OLLAMA_PORTS.includes(port as SupportedOllamaPort)
    ? port as SupportedOllamaPort
    : null
}

export function getOllamaBaseUrl(port?: SupportedOllamaPort, lanHost?: string) {
  const configuredUrl = process.env.OLLAMA_BASE_URL?.trim()
  const configuredHost = process.env.OLLAMA_HOST?.trim()
  const value = configuredUrl || configuredHost || '127.0.0.1:11434'
  const normalized = /^[a-z][a-z\d+.-]*:\/\//i.test(value) ? value : `http://${value}`
  const url = new URL(normalized)

  // OLLAMA_HOST is commonly configured as a bind address. A wildcard bind
  // address cannot be used as a destination by Aura's local server proxy.
  if (url.hostname === '0.0.0.0') url.hostname = '127.0.0.1'
  if (url.hostname === '[::]') url.hostname = '[::1]'
  if (port === 11435 && lanHost && isPrivateIpv4(lanHost)) url.hostname = lanHost
  if (port !== undefined) url.port = String(port)

  return url.toString().replace(/\/+$/, '')
}
