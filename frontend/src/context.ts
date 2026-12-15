import { createContext, useContext } from 'react'
import type { Me, Plan, WeekReviewResult } from './api'

interface AppState {
  me: Me
  plan: Plan
  /** Bilan de la semaine passée, fait à l'ouverture de l'app. */
  review: WeekReviewResult | null
  reload: () => Promise<void>
  signedOut: () => void
}

export const AppContext = createContext<AppState | null>(null)

export const useApp = () => useContext(AppContext)!
