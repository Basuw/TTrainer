import { useId, type CSSProperties } from 'react'
import type { Form, FormState, PainArea } from './api'
import { PainMap } from './body'

/** Échelle de Borg CR10 : ce que chaque note veut dire, pour noter sans hésiter. */
export const EFFORTS: [string, string][] = [
  ['Très facile', 'Tu pourrais continuer des heures.'],
  ['Facile', 'Respiration calme, tu parles sans effort.'],
  ['Modéré', 'Tu parles encore en phrases complètes.'],
  ['Un peu dur', 'Tu parles, mais tu le sens.'],
  ['Dur', 'Phrases courtes seulement.'],
  ['Dur +', 'Quelques mots à la fois.'],
  ['Très dur', 'Parler devient difficile.'],
  ['Très très dur', 'Tu ne tiens que quelques minutes à ce rythme.'],
  ['Presque maximal', 'À la limite de ce que tu peux.'],
  ['Maximal', 'Impossible d\'aller plus fort.'],
]

export const FEELS: [string, string, string][] = [
  ['1', '😫', 'Épuisé'], ['2', '😕', 'Fatigué'], ['3', '😐', 'Correct'], ['4', '🙂', 'Bien'], ['5', '😄', 'Au top'],
]

export const PAIN_AREAS: Record<PainArea, string> = {
  foot: 'Pied', ankle: 'Cheville', achilles: "Tendon d'Achille", shin: 'Tibia', calf: 'Mollet', knee: 'Genou', thigh: 'Cuisse',
  hip: 'Hanche', lower_back: 'Bas du dos', upper_back: 'Haut du dos', shoulder: 'Épaule', other: 'Autre',
}

export const PAINS = (n: number) => (n >= 7 ? 'Forte' : n >= 4 ? 'Modérée' : 'Légère')

export const FORM_STATES: Record<FormState, [string, string]> = {
  NEW: ['Pas encore jugée', 'Valide et note quelques séances : ta forme se calcule sur tes deux dernières semaines au moins.'],
  FRESH: ['Frais', 'Fatigue basse : bon moment pour une séance clé.'],
  BALANCED: ['En forme', 'Charge stable : continue comme prévu.'],
  TIRED: ['Fatigue présente', 'La fatigue s\'accumule : fais les séances avec retenue.'],
  OVERREACHED: ['Fatigue élevée', 'La charge monte trop vite : allège pour éviter la blessure.'],
}

/** Couleur d'une note de 1 à 10 : du vert (facile) au rouge (maximal). */
const hue = (n: number) => `hsl(${125 - (n - 1) * 14} 65% 45%)`

/** Note de 1 à 10 en pastilles colorées, avec le sens de la note choisie. */
export function Scale({ label, value, onChange, describe }: {
  label: string
  value: number | null
  onChange: (value: number) => void
  describe: (value: number) => [string, string]
}) {
  const name = useId()
  return (
    <fieldset className="scale">
      <legend>{label}</legend>
      <div>
        {Array.from({ length: 10 }, (_, i) => i + 1).map((n) => (
          <label key={n} style={{ '--tone': hue(n) } as CSSProperties}>
            <input type="radio" name={name} checked={value === n} onChange={() => onChange(n)} />
            <span>{n}<span className="sr-only"> : {describe(n)[0]}</span></span>
          </label>
        ))}
      </div>
      <p className="scale-meaning" aria-live="polite">
        {value ? <><strong style={{ color: hue(value) }}>{describe(value)[0]}</strong> {describe(value)[1]}</> : 'Choisis une note.'}
      </p>
    </fieldset>
  )
}

export function FeelPicker({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  const name = useId()
  return (
    <fieldset className="feel">
      <legend>Comment tu te sens</legend>
      <div>
        {FEELS.map(([v, face, text]) => (
          <label key={v}>
            <input type="radio" name={name} checked={value === v} onChange={() => onChange(v)} />
            <span><span className="face" aria-hidden="true">{face}</span>{text}</span>
          </label>
        ))}
      </div>
    </fieldset>
  )
}

/** Douleur après la séance : aucune, ou sa zone sur le schéma du corps et son intensité. */
export function PainPicker({ pain, area, onChange }: {
  pain: number | null
  area: PainArea | null
  onChange: (pain: number | null, area: PainArea | null) => void
}) {
  const name = useId()
  const hurts = pain !== null && pain > 0
  const pick = (key: PainArea) => onChange(hurts ? pain : 3, key)
  return (
    <fieldset className="pain">
      <legend>Une douleur ?</legend>
      <div className="chips-row">
        <label>
          <input type="radio" name={name} checked={pain === 0} onChange={() => onChange(0, null)} />
          <span>Aucune</span>
        </label>
        <label>
          <input type="radio" name={name} checked={hurts && area === 'other'} onChange={() => pick('other')} />
          <span>Ailleurs</span>
        </label>
      </div>
      <PainMap area={hurts ? area : null} onChange={pick} names={PAIN_AREAS} />
      {hurts && (
        <Scale label={`Intensité (${PAIN_AREAS[area!].toLowerCase()})`} value={pain} onChange={(n) => onChange(n, area)}
          describe={(n) => [PAINS(n), n >= 7 ? 'Pas de séance tant qu\'elle dure ; consulte si elle persiste.'
            : n >= 4 ? 'Séances faciles seulement, à surveiller.' : 'Une gêne : surveille-la.']} />
      )}
    </fieldset>
  )
}

/** La forme du moment : état, score, charge récente et récupération. */
export function FormCard({ form, compact = false }: { form: Form; compact?: boolean }) {
  const [title, text] = FORM_STATES[form.state]
  const change = Math.round((form.ratio - 1) * 100)
  return (
    <div className={`form-card form-${form.state.toLowerCase()}`}>
      <div className="form-head">
        <span className="eyebrow">Ta forme</span>
        <strong>{title}</strong>
        {form.score !== null && <span className="form-score"><b>{form.score}</b>/100</span>}
      </div>
      {form.score !== null && (
        <div className="bar" role="meter" aria-label="Score de forme" aria-valuemin={0} aria-valuemax={100} aria-valuenow={form.score}>
          <i style={{ width: `${form.score}%` }} />
        </div>
      )}
      <p className="meta">{text}</p>
      {!compact && (
        <dl className="form-facts">
          <div>
            <dt>Charge des 7 derniers jours</dt>
            <dd>{form.state === 'NEW' ? '—' : change === 0 ? 'comme ton habitude' : `${change > 0 ? '+' : ''}${change} % par rapport à ton habitude`}</dd>
          </div>
          <div>
            <dt>Récupération</dt>
            <dd>{form.recoveryHours > 0 ? `encore environ ${form.recoveryHours} h` : 'récupéré'}</dd>
          </div>
        </dl>
      )}
    </div>
  )
}

/** Classe du conseil du jour : orange quand la fatigue ou une douleur demande de lever le pied. */
export const adviceClass = (form: Form | null, text: string) =>
  `advice${(form && (form.state === 'TIRED' || form.state === 'OVERREACHED')) || text.startsWith('Douleur') ? ' warn' : ''}`
