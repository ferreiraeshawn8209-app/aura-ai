'use client'

import Link from 'next/link'
import { useEffect, useRef, useState } from 'react'
import { ArrowLeft, Download, ImagePlus, LoaderCircle, Sparkles, Video } from 'lucide-react'

type Creation = { kind: 'image' | 'video'; src: string; prompt: string; fileName: string }
type ApiError = { error?: unknown }
type ImageResponse = { data?: Array<{ b64_json?: unknown; media_type?: unknown; url?: unknown }> }
type VideoJob = { id?: unknown; status?: unknown; error?: unknown }

const wait = (milliseconds: number) => new Promise<void>((resolve) => window.setTimeout(resolve, milliseconds))

export default function CreationsPage() {
  const [prompt, setPrompt] = useState('')
  const [firstFrameImageUrl, setFirstFrameImageUrl] = useState('')
  const [duration, setDuration] = useState(4)
  const [busy, setBusy] = useState(false)
  const [status, setStatus] = useState('')
  const [error, setError] = useState('')
  const [creations, setCreations] = useState<Creation[]>([])
  const objectUrls = useRef<string[]>([])

  useEffect(() => () => objectUrls.current.forEach((url) => URL.revokeObjectURL(url)), [])

  async function openRouterHeaders(): Promise<Record<string, string>> {
    const sessionKey = window.sessionStorage.getItem('aura-openrouter-key')?.trim()
    if (sessionKey) return { Authorization: `Bearer ${sessionKey}` }
    const response = await fetch('/api/provider-keys', { cache: 'no-store' })
    const configured = response.ok ? await response.json() as { openrouter?: boolean } : null
    if (configured?.openrouter) return {}
    throw new Error('Add your OpenRouter API key in Aura Settings, then return here.')
  }

  async function requestJson<T>(url: string, init: RequestInit): Promise<T> {
    const authHeaders = await openRouterHeaders()
    const response = await fetch(url, {
      ...init,
      headers: { ...(init.body ? { 'Content-Type': 'application/json' } : {}), ...authHeaders, ...init.headers },
      cache: 'no-store',
    })
    if (!response.ok) {
      const payload = await response.json().catch(() => ({})) as ApiError
      throw new Error(typeof payload.error === 'string' ? payload.error : `Aura media request failed (${response.status}).`)
    }
    return await response.json() as T
  }

  async function createImage() {
    if (!prompt.trim()) { setError('Describe the image first.'); return }
    setBusy(true); setError(''); setStatus('Creating image…')
    try {
      const response = await requestJson<ImageResponse>('/api/media', {
        method: 'POST', body: JSON.stringify({ action: 'image', prompt: prompt.trim() }),
      })
      const image = response.data?.[0]
      let src: string
      if (typeof image?.b64_json === 'string') {
        const mediaType = typeof image.media_type === 'string' ? image.media_type : 'image/png'
        src = `data:${mediaType};base64,${image.b64_json}`
      } else if (typeof image?.url === 'string' && image.url.startsWith('https://')) {
        src = image.url
      } else {
        throw new Error('OpenRouter returned no viewable image. Try again or choose another image prompt.')
      }
      setCreations((items) => [{ kind: 'image', src, prompt: prompt.trim(), fileName: `aura-image-${Date.now()}.png` }, ...items])
      setStatus('Image created. Use the download button to save it.')
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not create the image.')
      setStatus('')
    } finally { setBusy(false) }
  }

  async function createVideo() {
    if (!prompt.trim()) { setError('Describe the video first.'); return }
    setBusy(true); setError(''); setStatus('Starting video…')
    try {
      const job = await requestJson<VideoJob>('/api/media', {
        method: 'POST',
        body: JSON.stringify({ action: 'video', prompt: prompt.trim(), duration, firstFrameImageUrl: firstFrameImageUrl.trim() }),
      })
      if (typeof job.id !== 'string' || !job.id) throw new Error('OpenRouter did not return a video job ID.')
      const started = Date.now()
      let complete = false
      while (Date.now() - started < 12 * 60 * 1_000) {
        await wait(5_000)
        const state = await requestJson<VideoJob>(`/api/media?jobId=${encodeURIComponent(job.id)}`, { method: 'GET' })
        const videoStatus = typeof state.status === 'string' ? state.status.toLowerCase() : 'pending'
        if (videoStatus === 'completed') { complete = true; break }
        if (['failed', 'cancelled', 'expired'].includes(videoStatus)) {
          throw new Error(typeof state.error === 'string' ? state.error : 'The video provider could not finish this clip.')
        }
        const elapsed = Math.floor((Date.now() - started) / 60_000)
        setStatus(elapsed ? `Creating video… ${elapsed} min` : 'Creating video… this may take a few minutes')
      }
      if (!complete) throw new Error('Video generation timed out. Try again later.')
      setStatus('Downloading video…')
      const authHeaders = await openRouterHeaders()
      const response = await fetch(`/api/media?jobId=${encodeURIComponent(job.id)}&content=1`, {
        headers: authHeaders, cache: 'no-store',
      })
      if (!response.ok) {
        const payload = await response.json().catch(() => ({})) as ApiError
        throw new Error(typeof payload.error === 'string' ? payload.error : `Could not download the video (${response.status}).`)
      }
      const src = URL.createObjectURL(await response.blob())
      objectUrls.current.push(src)
      setCreations((items) => [{ kind: 'video', src, prompt: prompt.trim(), fileName: `aura-video-${Date.now()}.mp4` }, ...items])
      setStatus('Video created. Use the download button to save it.')
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : 'Could not create the video.')
      setStatus('')
    } finally { setBusy(false) }
  }

  return (
    <main className="creations-page">
      <header className="creations-topbar">
        <Link href="/" className="creations-back"><ArrowLeft size={16} /> Back to Aura</Link>
        <span>IMAGE & VIDEO STUDIO</span>
      </header>
      <div className="creations-content">
        <div className="creations-heading">
          <div className="creations-heading-icon"><Sparkles size={21} /></div>
          <div><span className="eyebrow"><span /> AURA CREATIONS</span><h1>Make images and videos</h1><p>Describe an image, create a short video from text, or animate a starting image.</p></div>
        </div>

        <section className="creations-form" aria-label="Create images and videos">
          <label htmlFor="creation-prompt">What should Aura create?</label>
          <textarea id="creation-prompt" value={prompt} maxLength={2_000} rows={4} onChange={(event) => setPrompt(event.target.value)} placeholder="A cinematic close-up of a silver sports car driving through Johannesburg at night…" />
          <label htmlFor="first-frame-url">Starting image link <span>(optional, for image-to-video)</span></label>
          <input id="first-frame-url" type="url" value={firstFrameImageUrl} onChange={(event) => setFirstFrameImageUrl(event.target.value)} placeholder="https://example.com/starting-image.jpg" />
          <p className="creations-note">Use a public HTTPS link that opens the image directly. OpenRouter sends it to the video provider as the first frame. A photo stored only on your phone or PC needs to be hosted first.</p>
          <div className="creations-controls">
            <label htmlFor="clip-duration">Clip length</label>
            <select id="clip-duration" value={duration} onChange={(event) => setDuration(Number(event.target.value))}>
              <option value={4}>4 seconds</option><option value={6}>6 seconds</option><option value={8}>8 seconds</option>
            </select>
            <button type="button" onClick={() => void createImage()} disabled={busy}><ImagePlus size={16} /> Create image</button>
            <button type="button" className="creations-video-button" onClick={() => void createVideo()} disabled={busy}><Video size={16} /> {firstFrameImageUrl.trim() ? 'Animate image' : 'Create video'}</button>
          </div>
          <p className="creations-billing">Uses the OpenRouter key saved in Aura Settings. Provider usage can be billed. Video generation takes a few minutes.</p>
          {busy && <p className="creations-status" role="status"><LoaderCircle size={16} className="creations-spinner" />{status}</p>}
          {!busy && status && <p className="creations-status" role="status">{status}</p>}
          {error && <p className="creations-error" role="alert">{error}</p>}
        </section>

        {creations.length > 0 && <section className="creations-results" aria-label="Generated media">
          <h2>Your creations</h2>
          <div className="creations-grid">{creations.map((item) => <article className="creation-card" key={item.fileName}>
            <div className="creation-preview">{item.kind === 'image' ? <img src={item.src} alt={item.prompt} /> : <video src={item.src} controls playsInline />}</div>
            <div className="creation-card-copy"><strong>{item.kind === 'image' ? 'Image' : 'Video'}</strong><p>{item.prompt}</p></div>
            <a className="creation-download" href={item.src} download={item.fileName}><Download size={15} /> Download</a>
          </article>)}</div>
        </section>}
      </div>
    </main>
  )
}
