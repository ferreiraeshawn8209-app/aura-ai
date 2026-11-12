type StudyRecord = {
  protocolSection?: {
    identificationModule?: { nctId?: string; briefTitle?: string }
    statusModule?: { overallStatus?: string; lastUpdatePostDateStruct?: { date?: string } }
    designModule?: { phases?: string[] }
    conditionsModule?: { conditions?: string[] }
    descriptionModule?: { briefSummary?: string }
  }
}

type ArticleSummary = { title?: string; pubdate?: string; fulljournalname?: string }

function text(value: unknown, maxLength = 240) {
  return typeof value === 'string' ? value.trim().slice(0, maxLength) : ''
}

export async function GET() {
  const sourceErrors: { studies?: string; papers?: string } = {}
  const [studiesResult, papersResult] = await Promise.allSettled([
    (async () => {
      const url = new URL('https://clinicaltrials.gov/api/v2/studies')
      url.searchParams.set('query.term', 'aging')
      url.searchParams.set('format', 'json')
      url.searchParams.set('pageSize', '50')
      url.searchParams.set('sort', 'LastUpdatePostDate:desc')
      const response = await fetch(url, { cache: 'no-store', signal: AbortSignal.timeout(12_000) })
      if (!response.ok) throw new Error(`ClinicalTrials.gov returned ${response.status}.`)
      const payload = await response.json() as { studies?: StudyRecord[] }
      const relevantAgingStudy = /\b(?:aging|ageing|longevity|life extension|life ?span|healthspan|geroscience|geriatric|older adults|older people|frailty|senescence|biological age)\b/i
      return (payload.studies ?? []).flatMap((record) => {
        const protocol = record.protocolSection
        const id = text(protocol?.identificationModule?.nctId, 24)
        if (!/^NCT\d+$/.test(id)) return []
        const title = text(protocol?.identificationModule?.briefTitle, 300) || 'Untitled study'
        const relevanceText = [
          title,
          ...(protocol?.conditionsModule?.conditions ?? []),
          text(protocol?.descriptionModule?.briefSummary, 2_000),
        ].join(' ')
        if (!relevantAgingStudy.test(relevanceText)) return []
        return [{
          id,
          title,
          status: text(protocol?.statusModule?.overallStatus, 80) || 'Status not listed',
          updated: text(protocol?.statusModule?.lastUpdatePostDateStruct?.date, 32) || 'Date not listed',
          phase: (protocol?.designModule?.phases ?? []).map((phase) => text(phase, 40)).filter(Boolean).join(', ') || 'Phase not listed',
          url: `https://clinicaltrials.gov/study/${id}`,
        }]
      }).slice(0, 6)
    })(),
    (async () => {
      const searchUrl = new URL('https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esearch.fcgi')
      searchUrl.searchParams.set('db', 'pubmed')
      searchUrl.searchParams.set('term', '"healthy aging"[Title/Abstract] OR longevity[Title/Abstract] OR "life extension"[Title/Abstract]')
      searchUrl.searchParams.set('retmax', '20')
      searchUrl.searchParams.set('retmode', 'json')
      searchUrl.searchParams.set('sort', 'date')
      const searchResponse = await fetch(searchUrl, { cache: 'no-store', signal: AbortSignal.timeout(12_000) })
      if (!searchResponse.ok) throw new Error(`PubMed search returned ${searchResponse.status}.`)
      const search = await searchResponse.json() as { esearchresult?: { idlist?: string[] } }
      const ids = (search.esearchresult?.idlist ?? []).filter((id) => /^\d+$/.test(id)).slice(0, 20)
      if (!ids.length) return []

      const summaryUrl = new URL('https://eutils.ncbi.nlm.nih.gov/entrez/eutils/esummary.fcgi')
      summaryUrl.searchParams.set('db', 'pubmed')
      summaryUrl.searchParams.set('id', ids.join(','))
      summaryUrl.searchParams.set('retmode', 'json')
      const summaryResponse = await fetch(summaryUrl, { cache: 'no-store', signal: AbortSignal.timeout(12_000) })
      if (!summaryResponse.ok) throw new Error(`PubMed article details returned ${summaryResponse.status}.`)
      const summary = await summaryResponse.json() as { result?: { uids?: string[]; [id: string]: ArticleSummary | string[] | undefined } }
      const oldestPublication = Date.now() - 3 * 365.25 * 24 * 60 * 60 * 1000
      return ids.flatMap((id) => {
        const article = summary.result?.[id]
        if (!article || Array.isArray(article)) return []
        const item = article as ArticleSummary
        const published = text(item.pubdate, 60) || 'Publication date not listed'
        const publishedAt = Date.parse(published)
        if (Number.isFinite(publishedAt) && (publishedAt > Date.now() || publishedAt < oldestPublication)) return []
        return [{
          id,
          title: text(item.title, 300) || 'Untitled article',
          published,
          journal: text(item.fulljournalname, 120),
          url: `https://pubmed.ncbi.nlm.nih.gov/${id}/`,
        }]
      }).slice(0, 6)
    })(),
  ])

  const studies = studiesResult.status === 'fulfilled' ? studiesResult.value : (sourceErrors.studies = 'ClinicalTrials.gov could not be reached right now.', [])
  const papers = papersResult.status === 'fulfilled' ? papersResult.value : (sourceErrors.papers = 'PubMed could not be reached right now.', [])

  return Response.json({ fetchedAt: new Date().toISOString(), studies, papers, sourceErrors }, {
    headers: { 'Cache-Control': 'no-store' },
  })
}
