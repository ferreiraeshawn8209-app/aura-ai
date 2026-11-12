import { readFile, writeFile } from 'node:fs/promises'
import { resolve } from 'node:path'

const envFile = resolve(process.env.AURA_LOCAL_ENV_FILE?.trim() || `${process.cwd()}/.env.local`)
let writeQueue: Promise<void> = Promise.resolve()

/** Update one private local setting without disturbing other provider keys. */
export function updateLocalEnvValue(name: string, value: string | null): Promise<void> {
  if (!/^[A-Z][A-Z0-9_]*$/.test(name)) return Promise.reject(new Error('Invalid local setting name.'))
  const operation = writeQueue.then(async () => {
    let contents = ''
    try {
      contents = await readFile(envFile, 'utf8')
    } catch (error) {
      if (!(error instanceof Error && 'code' in error && error.code === 'ENOENT')) throw error
    }

    const keyLine = new RegExp(`^\\s*${name}\\s*=`)
    const lines = contents.split(/\r?\n/).filter((line) => !keyLine.test(line))
    while (lines.length && lines.at(-1) === '') lines.pop()
    if (value !== null) lines.push(`${name}=${JSON.stringify(value)}`)
    const next = lines.length ? `${lines.join('\n')}\n` : ''
    await writeFile(envFile, next, { encoding: 'utf8', mode: 0o600 })
  })
  writeQueue = operation.catch(() => undefined)
  return operation
}
