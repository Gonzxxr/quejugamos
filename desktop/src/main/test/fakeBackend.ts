import { createServer, type IncomingMessage, type ServerResponse } from 'node:http'
import type { AddressInfo } from 'node:net'

export interface Recorded {
  method: string
  path: string
  auth: string | null
  body: unknown
}

type Handler = (req: Recorded, res: ServerResponse) => void | Promise<void>

/** Backend HTTP falso en 127.0.0.1 para los tests: nunca se sale a internet. */
export async function fakeBackend(handler: Handler) {
  const requests: Recorded[] = []
  const server = createServer(async (req: IncomingMessage, res) => {
    const chunks: Buffer[] = []
    for await (const c of req) chunks.push(c as Buffer)
    const text = Buffer.concat(chunks).toString()
    const rec: Recorded = {
      method: req.method ?? 'GET',
      path: req.url ?? '/',
      auth: req.headers.authorization ?? null,
      body: text ? JSON.parse(text) : undefined
    }
    requests.push(rec)
    await handler(rec, res)
  })
  await new Promise<void>((r) => server.listen(0, '127.0.0.1', () => r()))
  const { port } = server.address() as AddressInfo
  return {
    url: `http://127.0.0.1:${port}`,
    requests,
    close: () =>
      new Promise<void>((r) => {
        server.closeAllConnections()
        server.close(() => r())
      })
  }
}

export function json(res: ServerResponse, status: number, body?: unknown, headers: Record<string, string> = {}) {
  res.writeHead(status, { 'Content-Type': 'application/json', ...headers })
  res.end(body === undefined ? '' : JSON.stringify(body))
}
