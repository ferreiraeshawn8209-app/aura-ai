'use client'

import { ChangeEvent, useEffect, useRef, useState } from 'react'
import { AudioLines, Download, RefreshCw, ShieldCheck, Upload } from 'lucide-react'

const SERVER_URL = 'http://127.0.0.1:7865'
const MAX_AUDIO_BYTES = 150 * 1024 * 1024
const REQUEST_TIMEOUT_MS = 10 * 60 * 1000

type ModelsResponse = { models?: unknown; model_directory?: unknown; detail?: unknown }

function describeError(error: unknown) {
  return error instanceof Error ? error.message : 'The local converter could not be reached.'
}

export default function RvcStudio() {
  const [models, setModels] = useState<string[]>([])
  const [modelDirectory, setModelDirectory] = useState('')
  const [model, setModel] = useState('')
  const [audio, setAudio] = useState<File | null>(null)
  const [pitch, setPitch] = useState(0)
  const [indexRate, setIndexRate] = useState(0.75)
  const [connected, setConnected] = useState(false)
  const [connecting, setConnecting] = useState(false)
  const [converting, setConverting] = useState(false)
  const [message, setMessage] = useState('Start the local converter, then test the connection.')
  const [error, setError] = useState(false)
  const [resultUrl, setResultUrl] = useState('')
  const [downloadName, setDownloadName] = useState('aura-converted.wav')
  const resultUrlRef = useRef('')

  useEffect(() => () => {
    if (resultUrlRef.current) URL.revokeObjectURL(resultUrlRef.current)
  }, [])

  function clearResult() {
    if (resultUrlRef.current) URL.revokeObjectURL(resultUrlRef.current)
    resultUrlRef.current = ''
    setResultUrl('')
  }

  async function testConnection() {
    setConnecting(true)
    setConnected(false)
    setError(false)
    setMessage('Checking the converter on this PC…')
    try {
      const response = await fetch(`${SERVER_URL}/models`, {
        cache: 'no-store',
        signal: AbortSignal.timeout(10_000),
      })
      const body = await response.json() as ModelsResponse
      if (!response.ok) {
        const detail = typeof body.detail === 'string' ? body.detail : `Connection check returned ${response.status}.`
        throw new Error(detail)
      }
      const available = Array.isArray(body.models)
        ? body.models.filter((entry): entry is string => typeof entry === 'string' && entry.length > 0)
        : null
      if (!available) throw new Error('The converter replied, but its voice list was not readable.')
      setModelDirectory(typeof body.model_directory === 'string' ? body.model_directory : '')
      setModels(available)
      setModel((current) => available.includes(current) ? current : available[0] ?? '')
      setConnected(true)
      setMessage(available.length
        ? `Connected. ${available.length} voice model${available.length === 1 ? '' : 's'} ready.`
        : 'Connected, but no voice models are installed yet.')
    } catch (connectionError) {
      setModels([])
      setModelDirectory('')
      setModel('')
      setError(true)
      setMessage(`${describeError(connectionError)} Start the local converter and try again.`)
    } finally {
      setConnecting(false)
    }
  }

  function selectAudio(event: ChangeEvent<HTMLInputElement>) {
    const selected = event.currentTarget.files?.[0] ?? null
    clearResult()
    setError(false)
    if (selected && selected.size > MAX_AUDIO_BYTES) {
      setAudio(null)
      setMessage('Choose an audio file smaller than 150 MB.')
      setError(true)
      event.currentTarget.value = ''
      return
    }
    setAudio(selected)
    if (selected) setMessage(`${selected.name} is ready to convert.`)
  }

  async function convertVocal() {
    if (!audio || !model || !connected || converting) return
    setConverting(true)
    setError(false)
    setMessage('Converting on this PC. Longer vocals can take a few minutes…')
    clearResult()
    const form = new FormData()
    form.set('audio', audio, audio.name)
    form.set('model', model)
    form.set('pitch', String(pitch))
    form.set('index_rate', String(indexRate))

    try {
      const response = await fetch(`${SERVER_URL}/convert`, {
        method: 'POST',
        body: form,
        signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
      })
      if (!response.ok) {
        const payload = await response.json().catch(() => ({})) as { detail?: unknown }
        throw new Error(typeof payload.detail === 'string' ? payload.detail : `Conversion failed (${response.status}).`)
      }
      if (!response.headers.get('content-type')?.includes('audio/')) {
        throw new Error('The converter returned a response that was not audio.')
      }
      const converted = await response.blob()
      if (!converted.size) throw new Error('The converter returned an empty audio file.')
      const nextUrl = URL.createObjectURL(converted)
      resultUrlRef.current = nextUrl
      setResultUrl(nextUrl)
      const safeModelName = model.replace(/[^a-z0-9_-]+/gi, '-').replace(/^-+|-+$/g, '') || 'voice'
      setDownloadName(`${audio.name.replace(/\.[^.]+$/, '')}-${safeModelName}-converted.wav`)
      setMessage('Done. Listen to the result or save the WAV file.')
    } catch (conversionError) {
      setError(true)
      setMessage(describeError(conversionError))
    } finally {
      setConverting(false)
    }
  }

  return (
    <section className="vdj-card rvc-studio" aria-labelledby="rvc-title">
      <div className="vdj-card-heading">
        <div><span className="music-eyebrow"><span /> LOCAL VOCAL TOOLS</span><h2 id="rvc-title">Singing Studio</h2></div>
        <span className={`vdj-status-dot ${connected ? 'is-connected' : ''}`}>{connected ? 'This PC' : 'Not connected'}</span>
      </div>
      <p className="vdj-description">Convert a dry vocal with an RVC model on this PC. The audio file is sent to the local converter at {SERVER_URL}.</p>
      <div className="vdj-setup-note"><ShieldCheck size={15} /><span>Use your own voice model or one you have permission to use. This server converts vocals; it does not train a new voice model. Conversion runs locally, and CPU mode can be slow.</span></div>
      <div className="rvc-connection-row">
        <span className="rvc-local-address">{SERVER_URL}</span>
        <button className="settings-button" type="button" onClick={() => void testConnection()} disabled={connecting || converting}>
          <RefreshCw size={15} className={connecting ? 'rvc-spinning' : ''} />
          <span>{connecting ? 'Checking…' : 'Test connection'}</span>
        </button>
      </div>
      <p className={`vdj-feedback ${error ? 'is-error' : ''}`} role="status" aria-live="polite">{message}</p>
      {connected && models.length === 0 && modelDirectory && <p className="vdj-description">Add an authorized <code>.pth</code> voice model to this folder, then refresh: <code>{modelDirectory}</code>. A matching <code>.index</code> file is optional.</p>}
      <div className="rvc-controls">
        <label htmlFor="rvc-model">Voice model
          <select id="rvc-model" className="settings-input" value={model} onChange={(event) => setModel(event.target.value)} disabled={!connected || models.length === 0 || converting}>
            {models.length === 0 && <option value="">{connected ? 'No models found' : 'Connect first'}</option>}
            {models.map((entry) => <option key={entry} value={entry}>{entry}</option>)}
          </select>
        </label>
        <label htmlFor="rvc-audio">Dry vocal file
          <span className="rvc-file-picker"><Upload size={15} /><span>{audio?.name ?? 'Choose an audio file'}</span><input id="rvc-audio" type="file" accept="audio/*,.wav,.mp3,.flac,.m4a,.ogg" onChange={selectAudio} disabled={converting} /></span>
        </label>
      </div>
      <div className="rvc-slider-row">
        <label htmlFor="rvc-pitch">Pitch shift <strong>{pitch > 0 ? `+${pitch}` : pitch} semitones</strong>
          <input id="rvc-pitch" type="range" min="-12" max="12" step="1" value={pitch} onChange={(event) => setPitch(Number(event.target.value))} disabled={converting} />
        </label>
        <label htmlFor="rvc-index">Model detail <strong>{Math.round(indexRate * 100)}%</strong>
          <input id="rvc-index" type="range" min="0" max="1" step="0.05" value={indexRate} onChange={(event) => setIndexRate(Number(event.target.value))} disabled={converting} />
        </label>
      </div>
      <div className="vdj-actions">
        <button className="save-button" type="button" onClick={() => void convertVocal()} disabled={!connected || !model || !audio || converting}>
          <AudioLines size={15} /> {converting ? 'Converting…' : 'Convert vocal'}
        </button>
      </div>
      {resultUrl && <div className="rvc-result"><audio controls preload="metadata" src={resultUrl}>Converted vocal playback</audio><a className="rvc-download" href={resultUrl} download={downloadName}><Download size={15} /> Save WAV</a></div>}
    </section>
  )
}
