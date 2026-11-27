'use strict'

const crypto = require('node:crypto')
const fs = require('node:fs')
const fsp = require('node:fs/promises')
const path = require('node:path')
const { spawn } = require('node:child_process')

/**
 * The one local model Aura prefers.
 *
 * Identity was verified against Hugging Face on 2026-11-26, not inferred from the family name:
 * `TheBloke/WizardLM-7B-uncensored-GGUF` is a GGUF quantisation of `QuixiAI/WizardLM-7B-Uncensored`
 * (Eric Hartford's repository; the old `ehartford/WizardLM-7B-Uncensored` path redirects there).
 * The Q4_K_M file is 4,081,009,920 bytes with the SHA-256 below, which the installer checks before
 * Ollama is allowed to import it. Its model card declares `license: other` (a Llama-derived base
 * trained on the unfiltered WizardLM dataset) and the GGUF repository ships no separate licence
 * file, so the licence is recorded as-is rather than guessed.
 */
const WIZARDLM = Object.freeze({
  tag: 'wizardlm-uncensored:7b-q4_k_m',
  family: 'WizardLM Uncensored',
  displayName: 'WizardLM 7B Uncensored (Q4_K_M)',
  repo: 'TheBloke/WizardLM-7B-uncensored-GGUF',
  baseModel: 'QuixiAI/WizardLM-7B-Uncensored (Eric Hartford)',
  licence: 'other — Llama-derived base on the unfiltered WizardLM dataset; no separate licence file in the GGUF repo',
  file: 'WizardLM-7B-uncensored.Q4_K_M.gguf',
  url: 'https://huggingface.co/TheBloke/WizardLM-7B-uncensored-GGUF/resolve/main/WizardLM-7B-uncensored.Q4_K_M.gguf',
  bytes: 4_081_009_920,
  sha256: '4280add7a95263033bfe6344f67eb96d78a2b265c20bd96f0445e0f5f1dc6baf',
  /** TheBloke's card gives this Vicuna prompt template for the model. */
  template:
    "A chat between a curious user and an artificial intelligence assistant. The assistant gives helpful, detailed, and polite answers to the user's questions. USER: {{ .Prompt }} ASSISTANT:",
  stops: ['USER:', 'ASSISTANT:'],
  temperature: 0.7,
  contextLength: 4096,
  /** The model earlier desktop builds shipped with; only this value is adopted away from. */
  legacyDefault: 'qwen3:4b-q4_K_M',
})

function MODELFILENAME(descriptor = WIZARDLM) {
  return `${descriptor.tag.replace(/[:/]/g, '-')}.Modelfile`
}

function modelfile(descriptor = WIZARDLM) {
  return [
    `FROM ./${descriptor.file}`,
    `TEMPLATE """${descriptor.template}"""`,
    ...descriptor.stops.map((stop) => `PARAMETER stop "${stop}"`),
    `PARAMETER temperature ${descriptor.temperature}`,
    `PARAMETER num_ctx ${descriptor.contextLength}`,
    '',
  ].join('\n')
}

/** The model Aura should keep configured once WizardLM is actually installed. */
function preferredModelAfterInstall(current, descriptor = WIZARDLM) {
  const value = String(current ?? '').trim()
  if (!value) return descriptor.tag
  if (value === descriptor.tag || value === descriptor.legacyDefault) return descriptor.tag
  return value
}

async function sha256File(file) {
  const hash = crypto.createHash('sha256')
  await new Promise((resolve, reject) => {
    const stream = fs.createReadStream(file)
    stream.on('data', (chunk) => hash.update(chunk))
    stream.on('error', reject)
    stream.on('end', resolve)
  })
  return hash.digest('hex')
}

async function sizeOf(file) {
  try {
    return (await fsp.stat(file)).size
  } catch {
    return 0
  }
}

/** Runs a command and rejects with its signal or exit code; [stdio] lets the CLI show Ollama's output. */
function runCommand(command, args, options = {}, stdio = 'inherit') {
  return new Promise((resolve, reject) => {
    const child = spawn(command, args, { ...options, stdio })
    child.on('error', reject)
    child.on('exit', (code, signal) => {
      if (code === 0) return resolve()
      reject(new Error(`${command} ${args.join(' ')} failed (${signal ?? `exit code ${code}`})`))
    })
  })
}

/**
 * Downloads the GGUF to [target], resuming a partial file.
 *
 * A server that ignores `Range` (answers 200 with the whole body) restarts the file instead of
 * appending a second copy, and a local file larger than the expected size is discarded. Progress is
 * reported as bytes so the Setup screen can draw the same bar it uses for an Ollama pull.
 */
async function downloadModel({
  descriptor = WIZARDLM,
  target,
  onProgress = () => {},
  signal,
  fetchImpl = fetch,
  throttleMs = 250,
}) {
  await fsp.mkdir(path.dirname(target), { recursive: true })
  let start = await sizeOf(target)
  if (start > descriptor.bytes) {
    await fsp.rm(target, { force: true })
    start = 0
  }
  if (start === descriptor.bytes) {
    onProgress({ status: 'downloading', completed: start, total: descriptor.bytes, resumed: true })
    return { completed: start, total: descriptor.bytes, resumed: true, downloaded: 0 }
  }

  const response = await fetchImpl(descriptor.url, {
    headers: {
      'accept-encoding': 'identity',
      ...(start > 0 ? { range: `bytes=${start}-` } : {}),
    },
    signal,
  })

  if (start > 0 && response.status === 416) {
    // The server says there is nothing past the offset; only acceptable if the file is complete.
    const size = await sizeOf(target)
    if (size === descriptor.bytes) return { completed: size, total: descriptor.bytes, resumed: true, downloaded: 0 }
    throw new Error('The download could not be resumed. Delete the partial file and try again.')
  }
  if (!response.ok) {
    throw new Error(`The model download failed with HTTP ${response.status}.`)
  }

  let completed = start
  if (start > 0 && response.status !== 206) {
    // Range was ignored and the full body is coming; start the file again rather than duplicate it.
    completed = 0
  }
  if (!response.body) throw new Error('The model download returned no body.')

  const out = fs.createWriteStream(target, { flags: completed > 0 ? 'a' : 'w' })
  let lastEmit = 0
  try {
    for await (const chunk of response.body) {
      if (signal?.aborted) throw Object.assign(new Error('The download was stopped.'), { name: 'AbortError' })
      const buffer = Buffer.from(chunk)
      completed += buffer.length
      if (!out.write(buffer)) await new Promise((resolve) => out.once('drain', resolve))
      const now = Date.now()
      if (now - lastEmit >= throttleMs || completed >= descriptor.bytes) {
        lastEmit = now
        onProgress({ status: 'downloading', completed, total: descriptor.bytes })
      }
    }
  } finally {
    await new Promise((resolve) => out.end(resolve))
  }

  const size = await sizeOf(target)
  if (size !== descriptor.bytes) {
    throw new Error(
      `The download ended at ${size} of ${descriptor.bytes} bytes. Run the install again to resume it.`,
    )
  }
  onProgress({ status: 'downloading', completed: size, total: descriptor.bytes })
  return { completed: size, total: descriptor.bytes, resumed: start > 0, downloaded: size - start }
}

/** Writes the Modelfile and imports the verified GGUF into Ollama under the canonical tag. */
async function createModel({ descriptor = WIZARDLM, modelDir, run }) {
  const gguf = path.join(modelDir, descriptor.file)
  const modelfilePath = path.join(modelDir, MODELFILENAME(descriptor))
  await fsp.writeFile(modelfilePath, modelfile(descriptor), 'utf8')
  if (typeof run !== 'function') throw new Error('Ollama could not be run from Aura.')
  await run('ollama', ['create', descriptor.tag, '-f', modelfilePath], { cwd: modelDir })
  return { model: descriptor.tag, gguf, modelfile: modelfilePath }
}

/**
 * Asks the model itself for a reply. A model is never reported as ready on the strength of the
 * import alone, because `ollama create` can succeed while the loaded model fails to answer.
 *
 * Every message names [model], since this is also useful for probing a model that is not WizardLM.
 * A thinking model can spend the whole token budget reasoning and return no `content`; that still
 * proves the model loaded and produced an answer, so it is accepted and reported separately. Only a
 * reply with neither content nor reasoning is the empty-reply failure.
 */
async function probeModel({ baseUrl, model, fetchImpl = fetch, timeoutMs = 180_000 }) {
  const response = await fetchImpl(`${baseUrl.replace(/\/+$/, '')}/api/chat`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      model,
      messages: [{ role: 'user', content: 'Reply with the single word: ready' }],
      stream: false,
      options: { num_predict: 32, temperature: 0 },
    }),
    signal: AbortSignal.timeout(timeoutMs),
  })
  if (!response.ok) {
    const detail = await response.text().catch(() => '')
    throw new Error(`${model} did not answer (HTTP ${response.status}). ${detail.slice(0, 200)}`.trim())
  }
  const data = await response.json().catch(() => null)
  const text = String(data?.message?.content ?? '').trim()
  const thinking = String(data?.message?.thinking ?? '').trim()
  if (!text && !thinking) {
    throw new Error(`${model} returned an empty reply, so it is not being reported as ready.`)
  }
  return { model: String(data?.model ?? model), text, thinking }
}

/**
 * Full install: resume the download, check it is the exact verified file, import it, then make the
 * model answer once before anything claims it is active.
 *
 * The GGUF is removed after a successful import because Ollama keeps its own copy; a failed import
 * leaves it in place so a retry does not download 4 GB again.
 */
async function installWizardLM({
  descriptor = WIZARDLM,
  modelDir,
  baseUrl,
  onProgress = () => {},
  signal,
  fetchImpl = fetch,
  run,
  logger,
  keepGguf = false,
}) {
  if (!modelDir) throw new Error('There is no folder to keep the model file in.')
  await fsp.mkdir(modelDir, { recursive: true })
  const target = path.join(modelDir, descriptor.file)

  onProgress({ status: 'checking', completed: await sizeOf(target), total: descriptor.bytes })
  const download = await downloadModel({ descriptor, target, onProgress, signal, fetchImpl })

  onProgress({ status: 'verifying', completed: descriptor.bytes, total: descriptor.bytes })
  const digest = await sha256File(target)
  if (digest !== descriptor.sha256) {
    await fsp.rm(target, { force: true })
    throw new Error(
      `The downloaded file did not match the verified SHA-256 for ${descriptor.repo}, so nothing was imported.`,
    )
  }
  logger?.info('The WizardLM file was verified.', { repo: descriptor.repo, bytes: descriptor.bytes })

  onProgress({ status: 'creating', completed: descriptor.bytes, total: descriptor.bytes })
  const created = await createModel({ descriptor, modelDir, run })

  onProgress({ status: 'testing', completed: descriptor.bytes, total: descriptor.bytes })
  const reply = await probeModel({ baseUrl, model: descriptor.tag, fetchImpl })
  // A thinking-only answer has no content, so the visible reply is whichever channel spoke.
  const visible = reply.text || reply.thinking
  logger?.info('WizardLM answered a test request.', { model: descriptor.tag, characters: visible.length })

  if (!keepGguf) await fsp.rm(target, { force: true }).catch(() => {})
  onProgress({ status: 'ready', completed: descriptor.bytes, total: descriptor.bytes })
  return { ok: true, model: descriptor.tag, reply: visible, download, gguf: created.gguf, kept: keepGguf }
}

module.exports = {
  WIZARDLM,
  MODELFILENAME,
  modelfile,
  preferredModelAfterInstall,
  sha256File,
  runCommand,
  downloadModel,
  createModel,
  probeModel,
  installWizardLM,
}

/**
 * `node local-model.cjs install` runs the same resume → verify → import → probe path the Setup
 * screen will use, so a PC install can be started and watched without Electron.
 */
if (require.main === module) {
  const os = require('node:os')

  const modelDir =
    process.env.AURA_MODEL_DIR ||
    path.join(process.env.APPDATA || path.join(os.homedir(), 'AppData', 'Roaming'), 'Aura T1000', 'models')
  const baseUrl = process.env.OLLAMA_HOST ? `http://${process.env.OLLAMA_HOST}` : 'http://127.0.0.1:11434'

  const ggufPath = path.join(modelDir, WIZARDLM.file)
  let lastProgressAt = 0

  console.log(`installing ${WIZARDLM.tag} into ${modelDir}`)
  installWizardLM({
    modelDir,
    baseUrl,
    run: runCommand,
    onProgress: (progress) => {
      const now = Date.now()
      // One percent of 4 GB is ~40 MB, which is minutes apart on a slow link, so time the lines
      // instead of waiting for the percentage to change. One-off statuses always print.
      if (progress.status === 'downloading' && now - lastProgressAt < 10_000) return
      lastProgressAt = now
      const percent = progress.total ? Math.floor((progress.completed / progress.total) * 100) : 0
      console.log(`${progress.status} ${percent}% (${progress.completed}/${progress.total})`)
    },
  })
    .then((result) => console.log(`\nmodel: ${result.model}\nreply: ${result.reply}`))
    .catch((error) => {
      console.error(`install failed: ${error.message}`)
      // The file survives a failed import or probe, so say where it is; the next run re-checks it.
      if (fs.existsSync(ggufPath)) {
        console.error(`Model file kept at ${ggufPath}; run this command again to resume or re-import.`)
      }
      process.exitCode = 1
    })
}
