import { useEffect, useRef, useState } from 'react'
import { api, type Analysis, type ImportResult } from './api'
import { clock, km, minutes, shortDate } from './format'
import type { Draft } from './profile'
import { Icon, useAction } from './ui'

/** Envoie des fichiers .fit ou .zip et renvoie l'analyse mise à jour. */
export function WatchImport({ onAnalysis }: { onAnalysis: (analysis: Analysis) => void }) {
  const input = useRef<HTMLInputElement>(null)
  const [result, setResult] = useState<ImportResult | null>(null)
  const [dragging, setDragging] = useState(false)
  const { busy, error, run } = useAction()

  const send = (files: FileList | null) => {
    if (!files?.length) return
    void run(async () => {
      const form = new FormData()
      for (const f of files) form.append('files', f)
      setResult(await api<ImportResult>('POST', '/activities/import', form))
      onAnalysis(await api<Analysis>('GET', '/activities/analysis'))
      if (input.current) input.current.value = ''
    })
  }

  return (
    <div className="watch-import">
      <div
        className={`dropzone ${dragging ? 'dragging' : ''}`}
        onDragOver={(e) => { e.preventDefault(); setDragging(true) }}
        onDragLeave={() => setDragging(false)}
        onDrop={(e) => { e.preventDefault(); setDragging(false); send(e.dataTransfer.files) }}
      >
        <Icon name="upload" />
        <p><strong>Dépose tes fichiers ici</strong> ou</p>
        <button type="button" className="primary" disabled={busy} onClick={() => input.current?.click()}>
          {busy ? 'Analyse en cours…' : 'Choisir des fichiers'}
        </button>
        <input ref={input} type="file" multiple accept=".fit,.zip" hidden onChange={(e) => send(e.target.files)} />
        <p className="help">Fichiers .fit, ou archive .zip de ton export complet. Seuls les résumés sont gardés, pas tes traces GPS.</p>
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      {result && (
        <p className="success" role="status">
          {result.imported} activité{result.imported > 1 ? 's' : ''} ajoutée{result.imported > 1 ? 's' : ''}
          {result.duplicates > 0 && `, ${result.duplicates} déjà présente${result.duplicates > 1 ? 's' : ''}`}
          {result.unreadable > 0 && `, ${result.unreadable} fichier${result.unreadable > 1 ? 's' : ''} ignoré${result.unreadable > 1 ? 's' : ''}`}.
        </p>
      )}
      <details className="howto">
        <summary>Comment récupérer mes fichiers ?</summary>
        <ul>
          <li><strong>COROS :</strong> sur le site COROS Training Hub, ouvre une activité et exporte-la au format .fit.</li>
          <li><strong>Garmin :</strong> dans ton compte Garmin, demande l'export de tes données. Tu reçois une archive .zip à déposer telle quelle.</li>
          <li><strong>Autres montres :</strong> toute application qui exporte en .fit convient.</li>
        </ul>
      </details>
    </div>
  )
}

export function useAnalysis() {
  const [analysis, setAnalysis] = useState<Analysis | null>(null)
  useEffect(() => {
    api<Analysis>('GET', '/activities/analysis').then(setAnalysis, () => setAnalysis(null))
  }, [])
  return [analysis, setAnalysis] as const
}

/** Les valeurs du profil que l'analyse permet de remplir. */
export function fromAnalysis(a: Analysis, draft: Draft): Partial<Draft> {
  const patch: Partial<Draft> = {}
  if (a.averageWeeklyMinutes > 0) {
    const weekly = Math.max(0.5, Math.round((a.averageWeeklyMinutes / 60) * 4) / 4)
    patch.weekly = String(weekly)
    if (!draft.max || Number(draft.max) < weekly) patch.max = String(Math.ceil(weekly * 1.3 * 4) / 4)
  }
  if (a.run) {
    patch.refDistance = String(a.run.distanceM)
    patch.refTime = clock(a.run.timeSec)
  }
  if (a.ftp) patch.ftp = String(a.ftp.value)
  if (a.maxHr) patch.maxHr = String(a.maxHr.value)
  return patch
}

const DISTANCES: [string, string][] = [['5000', '5 km'], ['10000', '10 km'], ['21097', 'Semi'], ['42195', 'Marathon']]

export function AnalysisStats({ analysis }: { analysis: Analysis }) {
  const { run, ftp, maxHr } = analysis
  return (
    <div className="stats">
      <div className="stat">
        <span className="eyebrow">Volume moyen</span>
        <strong>{minutes(analysis.averageWeeklyMinutes)}</strong>
        <span className="meta">par semaine, sur 4 semaines</span>
      </div>
      {ftp && (
        <div className="stat">
          <span className="eyebrow">FTP estimée</span>
          <strong>{ftp.value} W</strong>
          <span className="meta">95 % de ta meilleure puissance sur 20 min, le {shortDate(ftp.date)}</span>
        </div>
      )}
      {maxHr && (
        <div className="stat">
          <span className="eyebrow">FC max relevée</span>
          <strong>{maxHr.value} bpm</strong>
          <span className="meta">le {shortDate(maxHr.date)}</span>
        </div>
      )}
      {run && (
        <div className="stat wide">
          <span className="eyebrow">Course à pied · VDOT {run.vdot.toLocaleString('fr-FR')}</span>
          <div className="predictions">
            {DISTANCES.map(([d, label]) => (
              <span key={d}><span className="meta">{label}</span><strong>{clock(run.predictions[d])}</strong></span>
            ))}
          </div>
          <span className="meta">Temps possibles aujourd'hui, d'après ton {km(run.distanceM)} du {shortDate(run.date)} couru en {clock(run.timeSec)}.</span>
        </div>
      )}
    </div>
  )
}
