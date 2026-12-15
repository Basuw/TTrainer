import { useEffect, useState } from 'react'
import { api, type Discipline, type FixedActivity, type Level, type Profile, type ProfileCheck } from './api'
import { clock, DAY_NAMES, DAYS, DISCIPLINES, INTENSITIES, LEVELS, minutes, SPORTS } from './format'
import { Counter, Field, Icon, readClock, Segmented } from './ui'

/** Le profil tel qu'il est saisi : du texte dans les champs, converti à l'enregistrement. */
export interface Draft {
  levels: Record<Discipline, Level>
  sports: Discipline[]
  weekly: string
  max: string
  days: string[]
  longDay: string
  sessions: Record<Discipline, number>
  fixed: FixedActivity[]
  refDistance: string
  refTime: string
  ftp: string
  css: string
  maxHr: string
}

export type SetDraft = (patch: Partial<Draft>) => void

const SUGGESTED: Record<Discipline, number> = { RUN: 3, BIKE: 2, SWIM: 2, STRENGTH: 1 }

const hours = (min: number) => String(Math.round((min / 60) * 4) / 4)

export function fromProfile(p?: Profile): Draft {
  const sessions = { ...SUGGESTED, ...(p?.sessions ?? {}) }
  const sports = p
    ? DISCIPLINES.filter((d) => (p.sessions?.[d] ?? (d === 'RUN' ? 1 : 0)) > 0 || p.fixedActivities?.some((f) => f.sport === d))
    : (['RUN'] as Discipline[])
  return {
    levels: Object.fromEntries(DISCIPLINES.map((d) => [d, p?.levels?.[d] ?? p?.level ?? 'BEGINNER'])) as Record<Discipline, Level>,
    sports: sports.length ? sports : ['RUN'],
    weekly: p ? hours(p.weeklyMinutes) : '',
    max: p ? hours(p.maxWeeklyMinutes) : '',
    days: p?.days ?? ['TUESDAY', 'THURSDAY', 'SATURDAY', 'SUNDAY'],
    longDay: p?.longDay ?? 'SUNDAY',
    sessions,
    fixed: p?.fixedActivities ?? [],
    refDistance: p?.refDistanceM ? String(p.refDistanceM) : '',
    refTime: p?.refTimeSec ? clock(p.refTimeSec) : '',
    ftp: p?.ftp ? String(p.ftp) : '',
    css: p?.cssSec ? clock(p.cssSec) : '',
    maxHr: p?.maxHr ? String(p.maxHr) : '',
  }
}

export function toProfile(d: Draft): Profile {
  const message = check(d, 'all')
  if (message) throw new Error(message)
  // Discipline non pratiquée : 0 pour la muscu ; pour l'endurance, le plan décide si une course l'exige (triathlon).
  const sessions: Profile['sessions'] = {}
  for (const s of DISCIPLINES) {
    if (d.sports.includes(s)) sessions[s] = d.sessions[s]
    else if (s === 'STRENGTH') sessions[s] = 0
  }
  const levels = Object.fromEntries(d.sports.map((s) => [s, d.levels[s]])) as Partial<Record<Discipline, Level>>
  return {
    // Niveau général : celui de la course à pied, sinon du premier sport choisi. Il sert pour un sport sans niveau propre.
    level: d.levels[d.sports.includes('RUN') ? 'RUN' : d.sports[0] ?? 'RUN'],
    levels,
    weeklyMinutes: Math.round(Number(d.weekly) * 60),
    maxWeeklyMinutes: Math.round(Number(d.max) * 60),
    days: d.days,
    longDay: d.longDay,
    refDistanceM: d.refDistance ? Number(d.refDistance) : null,
    refTimeSec: readClock(d.refTime, 'Course récente', '49:30 ou 3:45:00'),
    ftp: d.ftp ? Number(d.ftp) : null,
    cssSec: readClock(d.css, 'Allure CSS', '1:55'),
    maxHr: d.maxHr ? Number(d.maxHr) : null,
    sessions,
    fixedActivities: d.fixed.map((f) => ({ ...f, label: f.label.trim() })),
  }
}

export type Section = 'sports' | 'time' | 'sessions' | 'fixed' | 'references' | 'all'

/** Vérifie une partie du profil. Renvoie le message à afficher, ou null. */
export function check(d: Draft, section: Section): string | null {
  const all = section === 'all'
  if ((all || section === 'sports') && d.sports.length === 0) return 'Choisis au moins un sport.'
  if (all || section === 'time') {
    const weekly = Number(d.weekly), max = Number(d.max)
    if (!d.weekly || !(weekly >= 0.5 && weekly <= 30)) return 'Indique ton volume actuel, entre 0,5 et 30 heures par semaine.'
    if (!d.max || !(max >= weekly && max <= 30)) return 'Le temps maximum doit être au moins égal à ton volume actuel.'
    if (d.days.length === 0) return "Choisis au moins un jour d'entraînement."
  }
  if (all || section === 'fixed') {
    for (const f of d.fixed) {
      if (f.sport === 'OTHER' && !f.label.trim()) return 'Donne un nom à ton autre sport, par exemple « Foot ».'
      if (!(f.minutes >= 10 && f.minutes <= 480)) return 'Une activité fixe doit durer entre 10 minutes et 8 heures.'
    }
  }
  if ((all || section === 'references') && Boolean(d.refDistance) !== Boolean(d.refTime.trim())) {
    return 'Indique à la fois la distance et le temps de ta course récente.'
  }
  return null
}

const LEVEL_LABELS: Record<Discipline, string> = {
  RUN: 'Course à pied', BIKE: 'Vélo', SWIM: 'Natation', STRENGTH: 'Renforcement',
}

export function SportsSection({ draft, set }: { draft: Draft; set: SetDraft }) {
  const toggle = (s: Discipline) =>
    set({ sports: draft.sports.includes(s) ? draft.sports.filter((x) => x !== s) : DISCIPLINES.filter((x) => x === s || draft.sports.includes(x)) })
  return (
    <>
      <fieldset>
        <legend>Tes disciplines</legend>
        <div className="choice-grid">
          {DISCIPLINES.map((s) => (
            <label key={s} className={`choice sport-${s.toLowerCase()}`}>
              <input type="checkbox" checked={draft.sports.includes(s)} onChange={() => toggle(s)} />
              <span className="sport-badge"><Icon name={s} /></span>
              <span>{SPORTS[s]}</span>
            </label>
          ))}
        </div>
      </fieldset>
      {draft.sports.length > 0 && (
        <fieldset className="levels">
          <legend>Ton niveau dans chaque sport</legend>
          <p className="help">
            Débutant : moins d'un an de pratique régulière. Intermédiaire : pratique régulière, quelques courses ou sorties longues.
            Confirmé : entraînement structuré depuis plusieurs saisons. Les séances de chaque sport s'adaptent à ce niveau.
          </p>
          {draft.sports.map((s) => (
            <Segmented key={s} label={LEVEL_LABELS[s]} value={draft.levels[s]} options={Object.entries(LEVELS) as [Level, string][]}
              onChange={(level) => set({ levels: { ...draft.levels, [s]: level } })} />
          ))}
        </fieldset>
      )}
    </>
  )
}

export function TimeSection({ draft, set }: { draft: Draft; set: SetDraft }) {
  const toggle = (day: string) => {
    const days = draft.days.includes(day) ? draft.days.filter((d) => d !== day) : DAYS.filter((d) => d === day || draft.days.includes(d))
    set({ days, longDay: days.length && !days.includes(draft.longDay) ? days.at(-1)! : draft.longDay })
  }
  return (
    <>
      <div className="row">
        <Field label="Heures par semaine en ce moment" help="Ta moyenne du dernier mois, tous sports d'endurance confondus.">
          {(id, help) => <input id={id} type="number" inputMode="decimal" min={0.5} max={30} step={0.25} aria-describedby={help}
            value={draft.weekly} onChange={(e) => set({ weekly: e.target.value })} />}
        </Field>
        <Field label="Heures maximum par semaine" help="Tout compris : renforcement et activités fixes de course, vélo et natation. Le plan ne dépassera jamais ce temps.">
          {(id, help) => <input id={id} type="number" inputMode="decimal" min={0.5} max={30} step={0.25} aria-describedby={help}
            value={draft.max} onChange={(e) => set({ max: e.target.value })} />}
        </Field>
      </div>
      <fieldset>
        <legend>Jours où tu peux t'entraîner</legend>
        <p className="help">Décoche les jours sans entraînement.</p>
        <div className="day-picker">
          {DAYS.map((day, i) => (
            <label key={day}>
              <input type="checkbox" checked={draft.days.includes(day)} onChange={() => toggle(day)} />
              <span>{DAY_NAMES[i].slice(0, 3)}</span>
            </label>
          ))}
        </div>
      </fieldset>
      <Field label="Jour de la séance longue">
        {(id) => (
          <select id={id} value={draft.longDay} onChange={(e) => set({ longDay: e.target.value })}>
            {DAYS.filter((d) => draft.days.includes(d)).map((d) => <option key={d} value={d}>{DAY_NAMES[DAYS.indexOf(d)]}</option>)}
          </select>
        )}
      </Field>
    </>
  )
}

export function SessionsSection({ draft, set }: { draft: Draft; set: SetDraft }) {
  return (
    <>
      <p className="help">Combien de séances veux-tu ou peux-tu faire chaque semaine ? Tes séances fixes comptent dedans.</p>
      <div className="counters">
        {draft.sports.map((s) => (
          <Counter key={s} label={SPORTS[s]} value={draft.sessions[s]} min={0} max={10}
            onChange={(n) => set({ sessions: { ...draft.sessions, [s]: n } })}>
            <span className={`sport-badge sport-${s.toLowerCase()}`}><Icon name={s} /></span>{SPORTS[s]}
          </Counter>
        ))}
      </div>
      <TimeNeeded draft={draft} />
      {draft.sports.includes('STRENGTH') && (
        <p className="help">Le renforcement est proposé par le plan. Pour faire ta propre séance, ajoute-la en activité fixe : elle remplace une séance proposée.</p>
      )}
    </>
  )
}

/**
 * Le nombre de séances est une cible : on montre le temps qu'il faut pour toutes les faire. Au-dessus du maximum, le profil
 * est refusé ; au-dessus du volume actuel, les premières semaines ont moins de séances.
 */
function TimeNeeded({ draft }: { draft: Draft }) {
  const [needed, setNeeded] = useState<ProfileCheck | null>(null)
  let body: Profile | null = null
  try {
    body = toProfile(draft)
  } catch {
    body = null
  }
  const key = body && JSON.stringify(body)
  useEffect(() => {
    if (!key) {
      setNeeded(null)
      return undefined
    }
    let live = true
    const timer = setTimeout(() => {
      api<ProfileCheck>('POST', '/profile/check', JSON.parse(key)).then((c) => { if (live) setNeeded(c) }, () => { if (live) setNeeded(null) })
    }, 400)
    return () => { live = false; clearTimeout(timer) }
  }, [key])
  if (!needed || !body) return null
  const min = needed.minimumWeekMinutes
  const [kind, text] = min > body.maxWeeklyMinutes
    ? ['impossible', `Ces séances demandent au moins ${minutes(min)} par semaine, plus que ton maximum de ${minutes(body.maxWeeklyMinutes)}. Augmente ton temps maximum ou retire des séances.`]
    : min > body.weeklyMinutes
      ? ['ambitious', `Ces séances demandent au moins ${minutes(min)} par semaine. Avec ton volume actuel de ${minutes(body.weeklyMinutes)}, les premières semaines en auront moins ; elles reviendront à mesure que ton volume monte.`]
      : ['realistic', `Ces séances demandent au moins ${minutes(min)} par semaine : ton temps actuel suffit.`]
  return <p className={`verdict verdict-${kind}`} role="status"><span>{text}</span></p>
}

export function FixedSection({ draft, set }: { draft: Draft; set: SetDraft }) {
  const update = (i: number, patch: Partial<FixedActivity>) => set({ fixed: draft.fixed.map((f, j) => (j === i ? { ...f, ...patch } : f)) })
  const add = () => set({ fixed: [...draft.fixed, { day: 'WEDNESDAY', sport: draft.sports[0] ?? 'RUN', label: '', minutes: 60, intensity: 'MODERATE' }] })
  return (
    <>
      <p className="help">
        Un club, une sortie en groupe, ta séance de muscu ou un autre sport (foot, escalade…) : le plan les garde chaque semaine et construit le reste autour.
      </p>
      {draft.fixed.length > 0 && (
        <ul className="fixed-list">
          {draft.fixed.map((f, i) => (
            <li key={i} className={`fixed-item sport-${f.sport.toLowerCase()}`}>
              <div className="row tight">
                <Field label="Jour">
                  {(id) => (
                    <select id={id} value={f.day} onChange={(e) => update(i, { day: e.target.value })}>
                      {DAYS.map((d, k) => <option key={d} value={d}>{DAY_NAMES[k]}</option>)}
                    </select>
                  )}
                </Field>
                <Field label="Activité">
                  {(id) => (
                    <select id={id} value={f.sport} onChange={(e) => update(i, { sport: e.target.value as FixedActivity['sport'] })}>
                      {DISCIPLINES.map((s) => <option key={s} value={s}>{SPORTS[s]}</option>)}
                      <option value="OTHER">Autre sport (hors plan)</option>
                    </select>
                  )}
                </Field>
                <Field label={f.sport === 'OTHER' ? 'Nom du sport' : 'Nom (facultatif)'}>
                  {(id) => <input id={id} maxLength={60} required={f.sport === 'OTHER'} placeholder={f.sport === 'OTHER' ? 'Foot' : 'Club du mardi'}
                    value={f.label} onChange={(e) => update(i, { label: e.target.value })} />}
                </Field>
                <Field label="Durée (min)">
                  {(id) => <input id={id} type="number" inputMode="numeric" min={10} max={480} step={5} value={f.minutes}
                    onChange={(e) => update(i, { minutes: Number(e.target.value) })} />}
                </Field>
              </div>
              <div className="fixed-foot">
                <Segmented label="Intensité" value={f.intensity} onChange={(intensity) => update(i, { intensity })}
                  options={Object.entries(INTENSITIES) as [FixedActivity['intensity'], string][]} />
                <button type="button" className="ghost" onClick={() => set({ fixed: draft.fixed.filter((_, j) => j !== i) })}>
                  <Icon name="close" /> Retirer
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}
      <button type="button" className="add" onClick={add} disabled={draft.fixed.length >= 14}><Icon name="plus" /> Ajouter une activité fixe</button>
    </>
  )
}

export function ReferencesSection({ draft, set }: { draft: Draft; set: SetDraft }) {
  return (
    <>
      <p className="help">Ils servent à calculer tes allures, tes puissances et tes zones cardiaques. Sans eux, les séances se règlent au ressenti.</p>
      <div className="row">
        <Field label="Course récente">
          {(id) => (
            <select id={id} value={draft.refDistance} onChange={(e) => set({ refDistance: e.target.value })}>
              <option value="">Aucune</option>
              <option value="5000">5 km</option>
              <option value="10000">10 km</option>
              <option value="21097">Semi-marathon</option>
              <option value="42195">Marathon</option>
            </select>
          )}
        </Field>
        <Field label="Temps sur cette course" help="Par exemple 49:30 ou 1:52:00.">
          {(id, help) => <input id={id} autoComplete="off" aria-describedby={help} value={draft.refTime} onChange={(e) => set({ refTime: e.target.value })} />}
        </Field>
      </div>
      <div className="row">
        <Field label="FC max (bpm)">
          {(id) => <input id={id} type="number" inputMode="numeric" min={120} max={230} value={draft.maxHr} onChange={(e) => set({ maxHr: e.target.value })} />}
        </Field>
        {draft.sports.includes('BIKE') && (
          <Field label="FTP vélo (watts)" help="La puissance que tu tiens environ une heure.">
            {(id, help) => <input id={id} type="number" inputMode="numeric" min={60} max={500} aria-describedby={help} value={draft.ftp} onChange={(e) => set({ ftp: e.target.value })} />}
          </Field>
        )}
        {draft.sports.includes('SWIM') && (
          <Field label="Allure CSS en natation" help="Ton allure au seuil aux 100 m, par exemple 1:55.">
            {(id, help) => <input id={id} autoComplete="off" aria-describedby={help} value={draft.css} onChange={(e) => set({ css: e.target.value })} />}
          </Field>
        )}
      </div>
    </>
  )
}
