'use strict'

/**
 * The local-model installer's download, verify and probe steps, exercised with a fake `fetch`.
 *
 * `downloadModel`, `installWizardLM` and `probeModel` all take their `fetchImpl` as a parameter, so
 * these tests never open a socket and never touch the real 4 GB download or `ollama`. A tiny
 * descriptor (36 bytes) stands in for WizardLM, and every file lives in a fresh temp directory.
 *
 * The behaviours covered are the ones a resume-based installer can get wrong:
 *   1. a partial file is continued from the byte already on disk, with a `Range` header, and the
 *      result is not a duplicated prefix;
 *   2. a file that is already complete is never requested again, so a server's 416 cannot fail an
 *      install that has nothing left to download — and a 416 for a genuinely partial file is refused
 *      rather than silently accepted;
 *   3. a server that ignores `Range` and returns the whole body restarts the file instead of
 *      appending a second copy;
 *   4. a digest mismatch deletes the file and imports nothing, so a corrupt download cannot become
 *      an Ollama model;
 *   5. an empty reply fails the probe, because a model that imports but says nothing is not ready
 *      — and a reply that only contains reasoning still counts as an answer.
 */

const assert = require('node:assert/strict')
const crypto = require('node:crypto')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const test = require('node:test')

const ELECTRON_DIR = path.join(__dirname, '..', 'electron')
const { downloadModel, installWizardLM, probeModel } = require(path.join(ELECTRON_DIR, 'local-model.cjs'))

/** A small stand-in for the GGUF; its length is the descriptor's `bytes`. */
const PAYLOAD = Buffer.from('0123456789abcdefghijklmnopqrstuvwxyz')
const DIGEST = crypto.createHash('sha256').update(PAYLOAD).digest('hex')

function descriptor(overrides = {}) {
  return {
    tag: 'test-model:tiny',
    repo: 'test/tiny',
    file: 'tiny.gguf',
    url: 'https://example.invalid/tiny.gguf',
    bytes: PAYLOAD.length,
    sha256: DIGEST,
    template: 'USER: {{ .Prompt }} ASSISTANT:',
    stops: [],
    temperature: 0,
    contextLength: 64,
    ...overrides,
  }
}

/** A temp folder that is removed afterwards, so no test leaves a file behind. */
function workspace(t) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aura-local-model-'))
  t.after(() => fs.rmSync(dir, { recursive: true, force: true }))
  return dir
}

/** An async iterable body, because the downloader consumes `response.body` chunk by chunk. */
function bodyOf(buffer, chunkSize = 8) {
  return (async function* chunks() {
    for (let at = 0; at < buffer.length; at += chunkSize) yield buffer.subarray(at, at + chunkSize)
  })()
}

/** Records every request so a test can see the headers and body a caller actually sent. */
function fakeFetch(respond) {
  const calls = []
  const impl = async (url, options = {}) => {
    const headers = options.headers ?? {}
    calls.push({ url, headers, options })
    return respond({ url, headers, count: calls.length })
  }
  impl.calls = calls
  return impl
}

test('a partial file is resumed from the byte already on disk', async (t) => {
  const dir = workspace(t)
  const target = path.join(dir, 'tiny.gguf')
  const already = 5
  fs.writeFileSync(target, PAYLOAD.subarray(0, already))

  const progress = []
  const fetchImpl = fakeFetch(() => ({ ok: true, status: 206, body: bodyOf(PAYLOAD.subarray(already)) }))
  const result = await downloadModel({
    descriptor: descriptor(),
    target,
    fetchImpl,
    onProgress: (event) => progress.push(event),
  })

  assert.equal(fetchImpl.calls.length, 1, 'a resumed download must make exactly one request')
  assert.equal(
    fetchImpl.calls[0].headers.range,
    `bytes=${already}-`,
    'the request must ask for the bytes that are missing, not the whole file',
  )
  assert.equal(result.resumed, true)
  assert.equal(result.completed, PAYLOAD.length)
  assert.equal(result.downloaded, PAYLOAD.length - already, 'only the missing bytes were transferred')
  assert.deepEqual(fs.readFileSync(target), PAYLOAD, 'the finished file must be the payload once, not twice')
  assert.equal(progress.at(-1).status, 'downloading')
  assert.equal(progress.at(-1).completed, PAYLOAD.length)
})

test('a 416 is never needed for a complete file, and refuses a partial one', async (t) => {
  await t.test('a complete file is reported as done without asking the server', async (t) => {
    const dir = workspace(t)
    const target = path.join(dir, 'tiny.gguf')
    fs.writeFileSync(target, PAYLOAD)

    const fetchImpl = fakeFetch(() => {
      throw new Error('a complete file must not be requested at all')
    })
    const progress = []
    const result = await downloadModel({
      descriptor: descriptor(),
      target,
      fetchImpl,
      onProgress: (event) => progress.push(event),
    })

    assert.equal(fetchImpl.calls.length, 0, 'a complete file must not be requested at all')
    assert.deepEqual(result, { completed: PAYLOAD.length, total: PAYLOAD.length, resumed: true, downloaded: 0 })
    assert.deepEqual(progress, [
      { status: 'downloading', completed: PAYLOAD.length, total: PAYLOAD.length, resumed: true },
    ])
  })

  await t.test('a 416 for a partial file is refused and the file is kept for deletion', async (t) => {
    const dir = workspace(t)
    const target = path.join(dir, 'tiny.gguf')
    fs.writeFileSync(target, PAYLOAD.subarray(0, 5))

    const fetchImpl = fakeFetch(() => ({ ok: false, status: 416, body: null }))
    await assert.rejects(
      downloadModel({ descriptor: descriptor(), target, fetchImpl }),
      /could not be resumed/,
      'a 416 with bytes still missing must not be treated as success',
    )
    assert.deepEqual(fs.readFileSync(target), PAYLOAD.subarray(0, 5), 'the partial file must survive for a retry')
  })
})

test('a server that ignores Range restarts the file instead of appending a second copy', async (t) => {
  const dir = workspace(t)
  const target = path.join(dir, 'tiny.gguf')
  fs.writeFileSync(target, PAYLOAD.subarray(0, 5))

  // Status 200 with the whole body: the server ignored the Range header.
  const fetchImpl = fakeFetch(() => ({ ok: true, status: 200, body: bodyOf(PAYLOAD) }))
  const result = await downloadModel({ descriptor: descriptor(), target, fetchImpl })

  assert.equal(fetchImpl.calls[0].headers.range, 'bytes=5-', 'the request still offered to resume')
  assert.equal(result.completed, PAYLOAD.length)
  assert.equal(fs.statSync(target).size, PAYLOAD.length, 'the file must not be the old prefix plus the whole body')
})

test('the happy path resumes, verifies, imports, probes and then deletes the GGUF', async (t) => {
  const dir = workspace(t)
  const target = path.join(dir, 'tiny.gguf')
  const already = 5
  fs.writeFileSync(target, PAYLOAD.subarray(0, already))

  const runCalls = []
  let imported = null
  const run = async (command, args, options = {}) => {
    runCalls.push({ command, args, options })
    // Read the file as `ollama create` would see it: the GGUF is deleted later in the run.
    imported = fs.readFileSync(target)
  }
  const progress = []
  const fetchImpl = fakeFetch(({ url }) => {
    if (url.includes('/api/chat')) {
      return { ok: true, json: async () => ({ model: 'test-model:tiny', message: { content: 'ready' } }) }
    }
    return { ok: true, status: 206, body: bodyOf(PAYLOAD.subarray(already)) }
  })

  const result = await installWizardLM({
    descriptor: descriptor(),
    modelDir: dir,
    baseUrl: 'http://127.0.0.1:11434',
    fetchImpl,
    run,
    onProgress: (event) => progress.push(event),
  })

  // Resume: only the missing bytes were fetched, and what was imported is the payload once.
  assert.equal(fetchImpl.calls.length, 2, 'one download request and one probe request')
  assert.deepEqual(imported, PAYLOAD, 'the imported file must be the whole payload, not a doubled prefix')
  assert.equal(result.download.resumed, true)

  // Verify + import: the exact file was imported under the canonical tag.
  assert.equal(result.model, 'test-model:tiny')
  assert.equal(runCalls.length, 1, 'ollama create runs exactly once')
  assert.equal(runCalls[0].command, 'ollama')
  // MODELFILENAME now derives from the descriptor's tag, so the file follows test-model:tiny.
  const modelfilePath = path.join(dir, 'test-model-tiny.Modelfile')
  assert.deepEqual(runCalls[0].args, ['create', 'test-model:tiny', '-f', modelfilePath])
  assert.equal(runCalls[0].options.cwd, dir, 'the Modelfile is imported from the model folder')
  assert.match(fs.readFileSync(modelfilePath, 'utf8'), /FROM \.\/tiny\.gguf/)

  // Probe: the model's reply is what the probe reported.
  assert.equal(result.reply, 'ready')

  // The GGUF is gone afterwards; the Modelfile stays so a re-import is possible.
  assert.equal(fs.existsSync(target), false, 'the GGUF is removed after a successful import')
  assert.ok(progress.some((event) => event.status === 'ready'), 'the run ends in the ready state')
})

test('a digest mismatch deletes the file and imports nothing', async (t) => {
  const dir = workspace(t)
  const fetchImpl = fakeFetch(() => ({ ok: true, status: 200, body: bodyOf(PAYLOAD) }))
  const run = (...args) => {
    throw new Error(`ollama must not run after a digest mismatch: ${args.join(' ')}`)
  }

  await assert.rejects(
    installWizardLM({
      descriptor: descriptor({ sha256: 'f'.repeat(64) }),
      modelDir: dir,
      baseUrl: 'http://127.0.0.1:11434',
      fetchImpl,
      run,
    }),
    /did not match the verified SHA-256/,
    'a file whose digest is wrong must not be imported',
  )

  assert.deepEqual(fs.readdirSync(dir), [], 'the wrong file and the Modelfile must not be left behind')
})

test('an empty reply fails the probe instead of reporting the model ready', async (t) => {
  const fetchImpl = fakeFetch(() => ({ ok: true, json: async () => ({ message: { content: '   \n ' } }) }))

  await assert.rejects(
    probeModel({ baseUrl: 'http://127.0.0.1:11434/', model: 'test-model:tiny', fetchImpl }),
    /test-model:tiny returned an empty reply/,
    'a model that imports but says nothing must not be reported as ready, and the error names it',
  )

  assert.equal(fetchImpl.calls.length, 1)
  assert.equal(fetchImpl.calls[0].url, 'http://127.0.0.1:11434/api/chat', 'the trailing slash on the base URL is handled')
  const body = JSON.parse(fetchImpl.calls[0].options.body)
  assert.equal(body.model, 'test-model:tiny')
  assert.equal(body.stream, false, 'the probe must ask for one complete answer')

  await t.test('the same probe returns the text when the model does answer', async () => {
    const answered = await probeModel({
      baseUrl: 'http://127.0.0.1:11434',
      model: 'test-model:tiny',
      fetchImpl: async () => ({ ok: true, json: async () => ({ model: 'test-model:tiny', message: { content: 'ready' } }) }),
    })
    assert.deepEqual(answered, { model: 'test-model:tiny', text: 'ready', thinking: '' })
  })

  await t.test('a thinking-only answer counts as answered, not as empty', async () => {
    // Ollama returns reasoning in `message.thinking`; a thinking model can spend its budget there.
    const answered = await probeModel({
      baseUrl: 'http://127.0.0.1:11434',
      model: 'thinking-model:tiny',
      fetchImpl: async () => ({
        ok: true,
        json: async () => ({ message: { content: '', thinking: 'The user wants one word: ready.' } }),
      }),
    })
    assert.deepEqual(answered, {
      model: 'thinking-model:tiny',
      text: '',
      thinking: 'The user wants one word: ready.',
    })
  })

  await t.test('an HTTP failure names the probed model, not WizardLM', async () => {
    await assert.rejects(
      probeModel({
        baseUrl: 'http://127.0.0.1:11434',
        model: 'qwen3:4b-q4_K_M',
        fetchImpl: async () => ({ ok: false, status: 500, text: async () => 'model not found' }),
      }),
      /qwen3:4b-q4_K_M did not answer \(HTTP 500\)\. model not found/,
    )
  })
})
