import type { Discipline, Format, Intensity, Level, Phase, Priority, Race, Sport, Step } from './api'

export const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
export const DAY_NAMES = ['Lundi', 'Mardi', 'Mercredi', 'Jeudi', 'Vendredi', 'Samedi', 'Dimanche']

export const SPORTS: Record<Sport, string> = {
  RUN: 'Course à pied', BIKE: 'Vélo', SWIM: 'Natation', TRIATHLON: 'Triathlon', STRENGTH: 'Renforcement', OTHER: 'Autre sport',
}

export const DISCIPLINES: Discipline[] = ['RUN', 'BIKE', 'SWIM', 'STRENGTH']

export const INTENSITIES: Record<Intensity, string> = { EASY: 'Facile', MODERATE: 'Modérée', HARD: 'Intense' }

export const LEVELS: Record<Level, string> = { BEGINNER: 'Débutant', INTERMEDIATE: 'Intermédiaire', ADVANCED: 'Confirmé' }

export const PHASES: Record<Phase, { name: string; goal: string }> = {
  BASE: { name: 'Base', goal: "Construire l'endurance et habituer le corps au volume." },
  BUILD: { name: 'Développement', goal: 'Augmenter la charge et travailler le seuil et la puissance aérobie.' },
  SPECIFIC: { name: 'Spécifique', goal: "S'entraîner à l'allure de la course." },
  TAPER: { name: 'Affûtage', goal: 'Réduire le volume pour arriver frais, en gardant du rythme.' },
  RACE: { name: 'Semaine de course', goal: 'Se reposer, rester mobile et courir.' },
  RECOVERY: { name: 'Récupération', goal: 'Laisser le corps absorber la course.' },
}

export const PRIORITIES: Record<Priority, { name: string; help: string }> = {
  A: { name: 'Objectif principal', help: 'Le plan est construit pour ce jour, avec un affûtage complet.' },
  B: { name: 'Objectif secondaire', help: 'La semaine est allégée, sans casser la préparation.' },
  C: { name: "Course d'entraînement", help: 'Elle remplace simplement la séance longue.' },
}

export const FORMATS: { group: string; options: [Format, string][] }[] = [
  {
    group: 'Course sur route',
    options: [['RUN_5K', '5 km'], ['RUN_10K', '10 km'], ['HALF_MARATHON', 'Semi-marathon'], ['MARATHON', 'Marathon'], ['RUN_OTHER', 'Autre distance']],
  },
  {
    group: 'Triathlon',
    options: [
      ['TRI_S', 'S (750 m, 20 km, 5 km)'],
      ['TRI_M', 'M (1,5 km, 40 km, 10 km)'],
      ['TRI_L', 'L ou 70.3 (1,9 km, 90 km, 21,1 km)'],
      ['TRI_XL', 'XL ou Ironman (3,8 km, 180 km, 42,2 km)'],
    ],
  },
]

export function raceLabel(race: Pick<Race, 'format' | 'customDistanceM'>): string {
  if (race.format === 'RUN_OTHER') return km(race.customDistanceM ?? 0)
  if (race.format.startsWith('TRI_')) return `Triathlon ${race.format.slice(4)}`
  return FORMATS[0].options.find(([value]) => value === race.format)![1]
}

/** Les dates de l'API sont des jours sans heure : on calcule en UTC pour éviter les décalages. */
const utc = (date: string) => new Date(`${date}T00:00:00Z`)

export const addDays = (date: string, days: number) => new Date(utc(date).getTime() + days * 864e5).toISOString().slice(0, 10)
export const daysBetween = (from: string, to: string) => Math.round((utc(to).getTime() - utc(from).getTime()) / 864e5)
export const weekday = (date: string) => (utc(date).getUTCDay() + 6) % 7
export const monday = (date: string) => addDays(date, -weekday(date))

const formatter = (options: Intl.DateTimeFormatOptions) => {
  const format = new Intl.DateTimeFormat('fr-FR', { timeZone: 'UTC', ...options })
  return (date: string) => format.format(utc(date))
}
export const longDate = formatter({ weekday: 'long', day: 'numeric', month: 'long' })
export const fullDate = formatter({ weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })
export const shortDate = formatter({ day: 'numeric', month: 'short' })
export const capital = (text: string) => text.charAt(0).toUpperCase() + text.slice(1)

export function minutes(total: number): string {
  const h = Math.floor(total / 60)
  const m = total % 60
  return h === 0 ? `${m}\u00a0min` : `${h}\u00a0h${m ? `\u00a0${String(m).padStart(2, '0')}` : ''}`
}

export function seconds(total: number): string {
  if (total >= 3600) return minutes(Math.round(total / 60))
  const m = Math.floor(total / 60)
  const s = total % 60
  return m === 0 ? `${s} s` : s === 0 ? `${m} min` : `${m} min ${s} s`
}

export const km = (meters: number) => `${(meters / 1000).toLocaleString('fr-FR', { maximumFractionDigits: 1 })} km`

/** 3725 → 1:02:05, 245 → 4:05 */
export function clock(total: number): string {
  const h = Math.floor(total / 3600)
  const m = Math.floor((total % 3600) / 60)
  const s = String(total % 60).padStart(2, '0')
  return h ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`
}

/** Lit « 49:30 » ou « 3:45:00 ». Renvoie null si le texte n'est pas un temps. */
export function parseClock(text: string): number | null {
  const match = /^(?:(\d{1,2}):)?(\d{1,3}):(\d{2})$/.exec(text.trim())
  if (!match) return null
  const [h, m, s] = [Number(match[1] ?? 0), Number(match[2]), Number(match[3])]
  return s > 59 || (match[1] && m > 59) ? null : h * 3600 + m * 60 + s
}

export function target(step: Step): string | null {
  if (step.metric === 'WATTS') return `${step.low} à ${step.high} W`
  if (step.metric && step.low != null && step.high != null) {
    return `${clock(step.low)} à ${clock(step.high)} ${step.metric === 'SEC_PER_KM' ? '/km' : '/100 m'}`
  }
  if (step.zone === 'RACE') return "À l'allure que tu vises le jour J"
  return step.rpe ? `Effort ${step.rpe}` : null
}
