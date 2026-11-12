import { readdir } from 'node:fs/promises'
import { homedir } from 'node:os'
import { join, relative, resolve, sep } from 'node:path'

export async function listSavedOllamaModels(): Promise<string[]> {
  const configuredPath = process.env.OLLAMA_MODELS?.trim().replace(/^"(.*)"$/, '$1')
  // This path is user data outside the app bundle. Prevent Turbopack from
  // tracing every file in the local Ollama model store into the deployment.
  const modelStore = resolve(/*turbopackIgnore: true*/ configuredPath || join(homedir(), '.ollama', 'models'))
  const manifestRoot = join(modelStore, 'manifests')
  const directories = [manifestRoot]
  const models: string[] = []

  try {
    while (directories.length > 0) {
      const directory = directories.pop()!
      const entries = await readdir(directory, { withFileTypes: true })
      for (const entry of entries) {
        const path = join(directory, entry.name)
        if (entry.isDirectory()) {
          directories.push(path)
          continue
        }
        if (!entry.isFile()) continue

        const segments = relative(manifestRoot, path).split(sep)
        if (segments.length < 3) continue
        let repositorySegments = segments.slice(1, -1)
        if (repositorySegments[0] === 'library') repositorySegments = repositorySegments.slice(1)
        const repository = repositorySegments.join('/')
        const tag = segments.at(-1)
        if (repository && tag) models.push(`${repository}:${tag}`)
      }
    }
  } catch {
    return []
  }

  return [...new Set(models)].sort((left, right) => left.localeCompare(right))
}
