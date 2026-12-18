export type Level = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED'
export type Priority = 'A' | 'B' | 'C'
export type Sport = 'SWIM' | 'BIKE' | 'RUN' | 'TRIATHLON' | 'STRENGTH' | 'OTHER'
export type Discipline = 'RUN' | 'BIKE' | 'SWIM' | 'STRENGTH'
export type Intensity = 'EASY' | 'MODERATE' | 'HARD'

export interface FixedActivity {
  day: string
  sport: Discipline | 'OTHER'
  label: string
  minutes: number
  intensity: Intensity
}
export type Phase = 'BASE' | 'BUILD' | 'SPECIFIC' | 'TAPER' | 'RACE' | 'RECOVERY'
export type Zone = 'Z1' | 'Z2' | 'Z3' | 'Z4' | 'Z5' | 'RACE'
export type Status = 'PLANNED' | 'DONE' | 'SKIPPED'
export type Format =
  | 'RUN_5K' | 'RUN_10K' | 'HALF_MARATHON' | 'MARATHON' | 'RUN_OTHER' | 'TRI_S' | 'TRI_M' | 'TRI_L' | 'TRI_XL'

export interface Profile {
  level: Level
  levels?: Partial<Record<Discipline, Level>>
  weeklyMinutes: number
  maxWeeklyMinutes: number
  days: string[]
  longDay: string
  refDistanceM: number | null
  refTimeSec: number | null
  ftp: number | null
  cssSec: number | null
  maxHr: number | null
  sessions: Partial<Record<Discipline, number>>
  fixedActivities: FixedActivity[]
}

export interface Best {
  value: number
  date: string
}

export interface Analysis {
  activityCount: number
  analysedDays: number
  averageWeeklyMinutes: number
  weeks: { start: string; minutes: Partial<Record<Sport, number>> }[]
  run: { vdot: number; distanceM: number; timeSec: number; date: string; predictions: Record<string, number> } | null
  ftp: Best | null
  maxHr: Best | null
}

export interface ActivitySummary {
  id: number
  startTime: string
  sport: Sport
  durationSec: number
  distanceM: number | null
  avgHr: number | null
  avgPower: number | null
}

export interface ImportResult {
  imported: number
  duplicates: number
  unreadable: number
}

export interface Race {
  id: number
  name: string
  date: string
  format: Format
  customDistanceM: number | null
  priority: Priority
  targetSec: number | null
}

export interface Step {
  label: string
  zone: Zone
  durationSec: number
  distanceM: number | null
  byDistance: boolean
  metric: 'SEC_PER_KM' | 'WATTS' | 'SEC_PER_100M' | null
  low: number | null
  high: number | null
  hrLow: number | null
  hrHigh: number | null
  rpe: string | null
  /** Exercice de la base (renforcement), pour afficher ses conseils. */
  exercise?: string | null
}

export interface Workout {
  id: number
  date: string
  sport: Sport
  type: string
  title: string
  purpose: string
  durationMin: number
  distanceM: number | null
  blocks: { repeat: number; steps: Step[] }[]
  status: Status
  raceId: number | null
  origin: 'PLAN' | 'USER' | 'COACH'
  locked: boolean
  feedbackRpe: number | null
  feedbackFeel: number | null
  feedbackNote: string | null
  /** Douleur de 0 à 10 après la séance, et sa zone. */
  feedbackPain: number | null
  feedbackPainArea: PainArea | null
  /** Dénivelé positif en mètres (course, vélo). */
  elevationM: number | null
  log: WorkoutLog | null
}

export type Muscle =
  | 'chest' | 'shoulders' | 'biceps' | 'triceps' | 'forearms' | 'abs' | 'obliques' | 'traps'
  | 'lats' | 'lower_back' | 'glutes' | 'quads' | 'hamstrings' | 'adductors' | 'calves' | 'hip_flexors'

export interface Exercise {
  id: string
  name: string
  muscles: Muscle[]
  secondary: Muscle[]
  equipment: string
  tips: string[]
  mistake: string
  /** Vidéo ou GIF de démonstration, servi par le site. */
  media?: string | null
}

/** Une série : tout est facultatif (répétitions, charge, durée). */
export interface SetLog {
  reps?: number | null
  weightKg?: number | null
  seconds?: number | null
}

/** Détail d'une activité saisie à la main. Extensible : de nouveaux champs viendront s'ajouter ici. */
export interface WorkoutLog {
  muscles: Muscle[]
  exercises: { exercise: string; sets: SetLog[] }[]
}

export type ZoneName = 'Z1' | 'Z2' | 'Z3' | 'Z4' | 'Z5'

/** Une étape : sa zone, et sa durée (minutes ou secondes) ou sa distance en mètres. */
export interface StepInput {
  label?: string
  minutes?: number
  seconds?: number
  meters?: number
  zone: ZoneName
}

/** Un bloc répété {@code repeat} fois (ex. 6 × 400 m Z5 + 1 min Z1). */
export interface BlockInput {
  repeat: number
  steps: StepInput[]
}

export interface ZoneRange {
  low: number
  high: number
}

/** Cinq zones par mesure (Z1 à Z5). Allures en s/km (course) ou s/100 m (natation), low = la plus rapide ; vélo en watts ; FC en bpm. */
export interface Zones {
  run: ZoneRange[] | null
  bike: ZoneRange[] | null
  swim: ZoneRange[] | null
  hr: ZoneRange[] | null
}

/** Zones choisies (null : aucune) et zones calculées depuis les repères (null là où un repère manque). */
export interface ZonesData {
  custom: Zones | null
  computed: Zones
}

export interface NewWorkout {
  date: string
  sport: Sport
  title: string
  purpose?: string
  /** Étapes simples, une fois chacune ; ou {@link blocks} pour une séance en boucles. */
  steps?: StepInput[]
  blocks?: BlockInput[]
  done?: boolean
  distanceM?: number | null
  elevationM?: number | null
  log?: WorkoutLog | null
}

export interface RaceResult {
  id: number
  date: string
  name: string
  distanceM: number
  timeSec: number
  raceId: number | null
}

export interface Progress {
  results: RaceResult[]
  records: { label: string; kind: 'TIME' | 'DISTANCE' | 'POWER'; value: number; date: string; source: 'RESULT' | 'WATCH' }[]
  trophies: { id: string; title: string; description: string; earned: boolean; date: string | null; progress: number | null; goal: number | null }[]
  level: { vdot: number; distanceM: number; timeSec: number; date: string; source: 'RESULT' | 'WATCH'; predictions: Record<string, number> } | null
  totals: { doneWorkouts: number; doneMinutes: number; feedbacks: number; results: number }
}

export interface CoachAction {
  type: 'MOVE' | 'ADD' | 'UPDATE' | 'REMOVE'
  workoutId: number
  date: string
  title: string
}

export interface CoachMessage {
  id: number
  role: 'user' | 'assistant'
  content: string
  actions: CoachAction[]
  createdAt: string
}

export interface Week {
  start: string
  phase: Phase
  lighter: boolean
  plannedMinutes: number
  goalId: number
}

export interface Plan {
  today: string
  weeks: Week[]
  warnings: string[]
  races: Race[]
  workouts: Workout[]
  /** Faisabilité de chaque course à venir, par identifiant. */
  feasibility: Record<string, Feasibility>
  /** Forme du moment ; null sans profil. */
  form: Form | null
  /** Conseil du jour selon la forme, par séance à faire aujourd'hui. */
  advice: Record<string, string>
}

export type FormState = 'NEW' | 'FRESH' | 'BALANCED' | 'TIRED' | 'OVERREACHED'

/** Forme sans IA : charge = minutes × effort ressenti ; habitude sur 42 jours, fatigue sur 7. */
export interface Form {
  state: FormState
  /** De 0 à 100 ; null tant qu'il n'y a pas assez de séances faites. */
  score: number | null
  habit: number
  fatigue: number
  /** Fatigue / habitude : au-delà de 1,3, la charge monte trop vite. */
  ratio: number
  recoveryHours: number
}

export type PainArea = 'foot' | 'ankle' | 'achilles' | 'shin' | 'calf' | 'knee' | 'thigh' | 'hip' | 'lower_back' | 'upper_back' | 'shoulder' | 'other'

export interface Pain {
  workoutId: number
  date: string
  title: string
  sport: Sport
  pain: number
  area: PainArea
  note: string | null
}

export interface Health {
  form: Form
  /** Dernière douleur notée dans les 3 derniers jours (0 : plus de douleur). */
  pain: number | null
  painArea: PainArea | null
  /** Douleurs des 90 derniers jours, la plus récente d'abord. */
  pains: Pain[]
}

export type Verdict = 'EASY' | 'REALISTIC' | 'AMBITIOUS' | 'IMPOSSIBLE'

/** Un objectif est-il à ta portée ? verdict null : pas assez de repères pour juger. */
export interface Feasibility {
  verdict: Verdict | null
  predictedSec: number | null
  minimumWeekMinutes: number
  message: string
}

export interface ProfileCheck {
  minimumWeekMinutes: number
  format: Format
}

export interface Me {
  email: string
  hasProfile: boolean
  /** Abonnement actif : le coach IA est ouvert. */
  subscribed: boolean
  /** Administrateur : passe outre les garde-fous. */
  admin: boolean
}

/** Bilan de la semaine passée ; {@code message} : null s'il n'y avait rien à juger. */
export interface WeekReview {
  weekStart: string
  plannedMin: number
  doneMin: number
  sessionsPlanned: number
  sessionsDone: number
  feel: number | null
  adjust: 'HOLD' | 'EASE' | null
  message: string | null
}

export interface WeekReviewResult {
  review: WeekReview
  /** Le bilan vient d'être fait : le plan a pu changer. */
  created: boolean
  /** Message du coach qui a relu la semaine, s'il vient de le faire. */
  coach: CoachMessage | null
}

export interface CoachStatus {
  enabled: boolean
  subscribed: boolean
  /** Messages encore possibles aujourd'hui ; null : sans limite. */
  remainingToday: number | null
  messages: CoachMessage[]
}

export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
  }
}

export async function api<T>(method: string, path: string, body?: unknown): Promise<T> {
  const csrf = document.cookie.split('; ').find((c) => c.startsWith('XSRF-TOKEN='))?.slice('XSRF-TOKEN='.length)
  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      method,
      headers: {
        ...(body === undefined || body instanceof FormData ? {} : { 'Content-Type': 'application/json' }),
        ...(csrf ? { 'X-XSRF-TOKEN': decodeURIComponent(csrf) } : {}),
      },
      body: body === undefined ? undefined : body instanceof FormData ? body : JSON.stringify(body),
    })
  } catch {
    throw new ApiError(0, 'Pas de connexion au serveur. Vérifie ton réseau et réessaie.')
  }
  const text = await response.text()
  if (!response.ok) {
    let detail: string | undefined
    try {
      detail = JSON.parse(text).detail
    } catch {
      // Réponse sans détail : on utilise le message par défaut.
    }
    throw new ApiError(response.status, detail ?? (response.status === 401 ? 'Reconnecte-toi.' : 'Le serveur a rencontré un problème. Réessaie dans un instant.'))
  }
  return (text ? JSON.parse(text) : undefined) as T
}
