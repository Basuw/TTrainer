export type Level = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED'
export type Priority = 'A' | 'B' | 'C'
export type Sport = 'SWIM' | 'BIKE' | 'RUN' | 'TRIATHLON'
export type Phase = 'BASE' | 'BUILD' | 'SPECIFIC' | 'TAPER' | 'RACE' | 'RECOVERY'
export type Zone = 'Z1' | 'Z2' | 'Z3' | 'Z4' | 'Z5' | 'RACE'
export type Status = 'PLANNED' | 'DONE' | 'SKIPPED'
export type Format =
  | 'RUN_5K' | 'RUN_10K' | 'HALF_MARATHON' | 'MARATHON' | 'RUN_OTHER' | 'TRI_S' | 'TRI_M' | 'TRI_L' | 'TRI_XL'

export interface Profile {
  level: Level
  weeklyMinutes: number
  maxWeeklyMinutes: number
  days: string[]
  longDay: string
  refDistanceM: number | null
  refTimeSec: number | null
  ftp: number | null
  cssSec: number | null
  maxHr: number | null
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
}

export interface Me {
  email: string
  hasProfile: boolean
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
        ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...(csrf ? { 'X-XSRF-TOKEN': decodeURIComponent(csrf) } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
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
