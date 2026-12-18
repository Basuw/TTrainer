import { useEffect, useState } from 'react'
import { api, type BlockInput, type Sport, type ZoneName, type ZoneRange, type Zones, type ZonesData } from './api'
import { clock, parseClock } from './format'
import { Counter, Icon } from './ui'

export const ZONE_NAMES: Record<ZoneName, string> = { Z1: 'Récup', Z2: 'Endurance', Z3: 'Tempo', Z4: 'Seuil', Z5: 'Max' }
const ZONE_KEYS = Object.keys(ZONE_NAMES) as ZoneName[]

/** Zones de l'athlète : les siennes, sinon celles calculées depuis ses repères. */
export function useZones() {
  const [data, setData] = useState<ZonesData | null>(null)
  useEffect(() => { api<ZonesData>('GET', '/zones').then(setData, () => setData(null)) }, [])
  return data
}

export const zoneList = (data: ZonesData | null, key: keyof Zones): ZoneRange[] | null => data?.custom?.[key] ?? data?.computed[key] ?? null

/** Cible d'une zone pour un sport : « 4:10-4:25 /km », « 210-240 W », ou rien sans repère. */
export function zoneTarget(data: ZonesData | null, sport: Sport, zone: ZoneName): string | null {
  const key = sport === 'RUN' ? 'run' : sport === 'BIKE' ? 'bike' : sport === 'SWIM' ? 'swim' : null
  const r = key && zoneList(data, key)?.[ZONE_KEYS.indexOf(zone)]
  if (!r) return null
  return key === 'bike' ? `${r.low}-${r.high} W` : `${clock(r.low)}-${clock(r.high)} ${key === 'run' ? '/km' : '/100 m'}`
}

interface DraftStep { label: string; by: 'time' | 'distance'; value: string; zone: ZoneName }
export interface DraftBlock { repeat: number; steps: DraftStep[] }

const step = (label: string, by: DraftStep['by'], value: string, zone: ZoneName): DraftStep => ({ label, by, value, zone })

/** Une distance se compte en mètres, sauf à vélo (km). */
const unit = (sport: Sport) => (sport === 'BIKE' ? 'km' : 'm')

/** Une séance de départ à modifier : échauffement, fractionné, retour au calme. */
export function preset(sport: Sport): DraftBlock[] {
  if (sport === 'SWIM') {
    return [{ repeat: 1, steps: [step('Échauffement', 'distance', '300', 'Z2')] },
      { repeat: 8, steps: [step('100 m', 'distance', '100', 'Z4'), step('Récup', 'time', '0:20', 'Z1')] },
      { repeat: 1, steps: [step('Retour au calme', 'distance', '200', 'Z1')] }]
  }
  if (sport === 'BIKE') {
    return [{ repeat: 1, steps: [step('Échauffement', 'time', '15', 'Z2')] },
      { repeat: 4, steps: [step('Seuil', 'time', '8', 'Z4'), step('Récup', 'time', '3', 'Z1')] },
      { repeat: 1, steps: [step('Retour au calme', 'time', '10', 'Z1')] }]
  }
  return [{ repeat: 1, steps: [step('Échauffement', 'time', '15', 'Z2')] },
    { repeat: 6, steps: [step('400 m', 'distance', '400', 'Z5'), step('Trot', 'time', '1:30', 'Z1')] },
    { repeat: 1, steps: [step('Retour au calme', 'time', '10', 'Z1')] }]
}

/** Durée écrite « 12 » (minutes) ou « 1:30 » (minutes:secondes), en secondes. */
function seconds(text: string): number | null {
  const t = text.trim()
  if (/^\d{1,3}$/.test(t)) return Number(t) * 60
  return parseClock(t)
}

/** Les blocs à envoyer au serveur ; une erreur dit quelle étape corriger. */
export function toBlocks(blocks: DraftBlock[], sport: Sport): BlockInput[] {
  return blocks.map((b, i) => ({
    repeat: b.repeat,
    steps: b.steps.map((s, j) => {
      const where = `Bloc ${i + 1}, étape ${j + 1}`
      const label = s.label.trim() || undefined
      if (s.by === 'time') {
        const sec = seconds(s.value)
        if (sec === null || sec < 5) throw new Error(`${where} : écris la durée en minutes (12) ou en minutes:secondes (1:30).`)
        return { label, seconds: sec, zone: s.zone }
      }
      const value = Number(s.value.replace(',', '.'))
      const meters = Math.round(value * (unit(sport) === 'km' ? 1000 : 1))
      if (!(meters >= 25)) throw new Error(`${where} : indique une distance (25 m au moins).`)
      return { label, meters, zone: s.zone }
    }),
  }))
}

/** Résumé : « 6 × (400 m + 1:30) » par bloc, et le total de temps et de distance connus. */
function summary(blocks: DraftBlock[], sport: Sport): string {
  let sec = 0, meters = 0
  for (const b of blocks) {
    for (const s of b.steps) {
      if (s.by === 'time') sec += b.repeat * (seconds(s.value) ?? 0)
      else meters += b.repeat * Number(s.value.replace(',', '.') || 0) * (unit(sport) === 'km' ? 1000 : 1)
    }
  }
  return [sec > 0 && clock(sec), meters > 0 && (meters >= 1000 ? `${(meters / 1000).toLocaleString('fr-FR', { maximumFractionDigits: 2 })} km` : `${meters} m`)]
    .filter(Boolean).join(' + ')
}

/** Construction d'une séance : blocs répétés, chaque étape au temps ou à la distance, dans une zone. */
export function WorkoutBuilder({ sport, blocks, onChange }: { sport: Sport; blocks: DraftBlock[]; onChange: (blocks: DraftBlock[]) => void }) {
  const zones = useZones()
  const distances = sport === 'RUN' || sport === 'BIKE' || sport === 'SWIM'
  const setBlock = (i: number, patch: Partial<DraftBlock>) => onChange(blocks.map((b, k) => (k === i ? { ...b, ...patch } : b)))
  const setStep = (i: number, j: number, patch: Partial<DraftStep>) =>
    setBlock(i, { steps: blocks[i].steps.map((s, k) => (k === j ? { ...s, ...patch } : s)) })
  const total = summary(blocks, sport)
  return (
    <fieldset className="builder">
      <legend>Déroulé de la séance</legend>
      <ol>
        {blocks.map((b, i) => (
          <li key={i} className={`builder-block${b.repeat > 1 ? ' loop' : ''}`}>
            <div className="builder-head">
              <strong>{b.repeat > 1 ? `Boucle ${i + 1}` : `Bloc ${i + 1}`}</strong>
              <Counter label={`Bloc ${i + 1} : répétitions`} value={b.repeat} min={1} max={50} onChange={(n) => setBlock(i, { repeat: n })}>
                <span className="meta">Répéter</span>
              </Counter>
              <button type="button" className="ghost icon-button" aria-label={`Retirer le bloc ${i + 1}`} disabled={blocks.length === 1}
                onClick={() => onChange(blocks.filter((_, k) => k !== i))}><Icon name="close" /></button>
            </div>
            {b.steps.map((s, j) => {
              const target = zoneTarget(zones, sport, s.zone)
              const name = `Bloc ${i + 1}, étape ${j + 1}`
              return (
                <div key={j} className={`builder-step zone-${s.zone.toLowerCase()}`}>
                  <input aria-label={`${name} : nom`} placeholder="Nom (facultatif)" maxLength={120} value={s.label}
                    onChange={(e) => setStep(i, j, { label: e.target.value })} />
                  {distances && (
                    <select aria-label={`${name} : au temps ou à la distance`} value={s.by}
                      onChange={(e) => setStep(i, j, { by: e.target.value as DraftStep['by'], value: '' })}>
                      <option value="time">Temps</option>
                      <option value="distance">Distance</option>
                    </select>
                  )}
                  <span className="builder-value">
                    <input aria-label={`${name} : ${s.by === 'time' ? 'durée en minutes ou minutes:secondes' : `distance en ${unit(sport)}`}`}
                      inputMode={s.by === 'time' ? 'text' : 'decimal'} placeholder={s.by === 'time' ? '12 ou 1:30' : unit(sport) === 'km' ? '20' : '400'}
                      value={s.value} onChange={(e) => setStep(i, j, { value: e.target.value })} />
                    <span className="meta">{s.by === 'time' ? 'min' : unit(sport)}</span>
                  </span>
                  <select aria-label={`${name} : zone`} value={s.zone} onChange={(e) => setStep(i, j, { zone: e.target.value as ZoneName })}>
                    {ZONE_KEYS.map((z) => <option key={z} value={z}>{z} · {ZONE_NAMES[z]}</option>)}
                  </select>
                  <button type="button" className="ghost icon-button" aria-label={`Retirer : ${name}`} disabled={b.steps.length === 1}
                    onClick={() => setBlock(i, { steps: b.steps.filter((_, k) => k !== j) })}><Icon name="close" /></button>
                  {target && <span className="builder-target meta">{target}</span>}
                </div>
              )
            })}
            {b.steps.length < 10 && (
              <button type="button" className="ghost" onClick={() => setBlock(i, { steps: [...b.steps, step('', 'time', '', 'Z1')] })}>
                <Icon name="plus" /> Étape
              </button>
            )}
          </li>
        ))}
      </ol>
      <div className="builder-add">
        <button type="button" onClick={() => onChange([...blocks, { repeat: 1, steps: [step('', 'time', '10', 'Z2')] }])}>
          <Icon name="plus" /> Bloc
        </button>
        <button type="button" onClick={() => onChange([...blocks, { repeat: 5, steps: [step('Effort', 'time', '2', 'Z4'), step('Récup', 'time', '1', 'Z1')] }])}>
          <Icon name="plus" /> Boucle (effort + récup)
        </button>
      </div>
      {total && <p className="meta">Total connu : {total}. La durée des étapes en distance s'estime selon tes zones.</p>}
    </fieldset>
  )
}
