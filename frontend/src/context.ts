import { createContext, useContext } from 'react'
import type { Me, Plan } from './api'

interface AppState {
  me: Me
  plan: Plan
  reload: () => Promise<void>
  signedOut: () => void
}

export const AppContext = createContext<AppState | null>(null)

export const useApp = () => useContext(AppContext)!
