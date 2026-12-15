import type { KeyboardEvent } from 'react'
import type { Muscle } from './api'

export const MUSCLES: Record<Muscle, string> = {
  chest: 'Pectoraux', shoulders: 'Épaules', biceps: 'Biceps', triceps: 'Triceps', forearms: 'Avant-bras',
  abs: 'Abdominaux', obliques: 'Obliques', traps: 'Trapèzes', lats: 'Dorsaux', lower_back: 'Lombaires',
  glutes: 'Fessiers', quads: 'Quadriceps', hamstrings: 'Ischio-jambiers', adductors: 'Adducteurs',
  calves: 'Mollets', hip_flexors: 'Fléchisseurs de hanche',
}

type Points = [number, number][]

/** Courbe fermée et lisse (Catmull-Rom) passant par les points. */
function smooth(p: Points): string {
  const n = p.length
  const f = (x: number) => Math.round(x * 10) / 10
  let d = `M${p[0][0]},${p[0][1]}`
  for (let i = 0; i < n; i++) {
    const a = p[(i - 1 + n) % n], b = p[i], c = p[(i + 1) % n], e = p[(i + 2) % n]
    d += `C${f(b[0] + (c[0] - a[0]) / 6)},${f(b[1] + (c[1] - a[1]) / 6)} ${f(c[0] - (e[0] - b[0]) / 6)},${f(c[1] - (e[1] - b[1]) / 6)} ${c[0]},${c[1]}`
  }
  return d + 'Z'
}

const mirror = (p: Points): Points => p.map(([x, y]) => [200 - x, y])

/** Contour du corps, moitié gauche, dans un cadre de 200 × 440 ; la moitié droite est son miroir. */
const OUTLINE: Points = [[91, 47], [90, 58], [78, 63], [63, 67], [51, 73], [45, 86], [43, 104], [43, 124], [44, 146], [39, 166], [36, 188],
  [37, 202], [35, 214], [38, 228], [45, 232], [51, 222], [51, 206], [55, 190], [59, 170], [61, 152], [61, 130], [62, 110], [66, 102], [69, 120],
  [70, 140], [72, 160], [71, 176], [68, 192], [64, 210], [62, 236], [63, 264], [66, 290], [68, 306], [66, 322], [62, 344], [63, 368], [67, 392],
  [70, 410], [68, 420], [70, 430], [84, 432], [88, 426], [86, 414], [86, 404], [89, 384], [90, 356], [88, 330], [90, 310], [93, 290], [96, 260],
  [98, 236], [100, 220]]
const SILHOUETTE = smooth([...OUTLINE, ...mirror(OUTLINE).reverse()])

const SHOULDER: Points = [[69, 68], [57, 70], [48, 80], [46, 94], [49, 106], [55, 102], [61, 90], [70, 82], [77, 74]]
const UPPER_ARM: Points = [[53, 110], [49, 124], [50, 138], [55, 148], [60, 146], [61, 132], [61, 116], [58, 108]]
const FOREARM: Points = [[48, 154], [43, 170], [40, 188], [42, 199], [48, 199], [54, 186], [58, 168], [59, 154], [54, 150]]

type View = 'front' | 'back'

/**
 * Muscles de chaque vue, moitié gauche (dessinée aussi en miroir), sauf {@code center}. {@code main} : la vue où le muscle
 * se choisit au clavier ; dans l'autre vue, il se clique seulement.
 */
const ZONES: { muscle: Muscle; view: View; points?: Points; center?: string; main?: boolean }[] = [
  { muscle: 'shoulders', view: 'front', main: true, points: SHOULDER },
  { muscle: 'chest', view: 'front', main: true, points: [[98, 76], [84, 73], [71, 78], [64, 90], [66, 104], [78, 110], [90, 110], [98, 106]] },
  { muscle: 'biceps', view: 'front', main: true, points: UPPER_ARM },
  { muscle: 'forearms', view: 'front', main: true, points: FOREARM },
  { muscle: 'obliques', view: 'front', main: true, points: [[86, 113], [77, 118], [72, 134], [73, 154], [76, 172], [83, 183], [88, 172], [88, 130]] },
  { muscle: 'abs', view: 'front', main: true, center: 'abs' },
  { muscle: 'hip_flexors', view: 'front', main: true, points: [[84, 190], [78, 198], [80, 206], [90, 212], [97, 214], [97, 206], [91, 196]] },
  { muscle: 'quads', view: 'front', main: true, points: [[75, 204], [67, 226], [65, 254], [69, 282], [77, 298], [86, 298], [92, 284], [93, 256], [91, 230], [86, 216]] },
  { muscle: 'adductors', view: 'front', main: true, points: [[97, 220], [93, 234], [91, 252], [93, 264], [97, 250], [99, 230]] },
  { muscle: 'calves', view: 'front', points: [[70, 322], [65, 342], [66, 366], [71, 390], [78, 392], [84, 370], [86, 344], [84, 324], [77, 318]] },
  { muscle: 'traps', view: 'back', main: true, center: smooth([[100, 50], [90, 56], [76, 62], [66, 68], [79, 75], [89, 89], [96, 108], [100, 122],
    [104, 108], [111, 89], [121, 75], [134, 68], [124, 62], [110, 56]]) },
  { muscle: 'shoulders', view: 'back', points: SHOULDER },
  { muscle: 'lats', view: 'back', main: true, points: [[68, 90], [64, 106], [67, 124], [75, 142], [86, 154], [96, 156], [96, 134], [91, 114], [82, 98]] },
  { muscle: 'triceps', view: 'back', main: true, points: UPPER_ARM },
  { muscle: 'forearms', view: 'back', points: FOREARM },
  { muscle: 'lower_back', view: 'back', main: true, points: [[98, 138], [93, 142], [91, 158], [92, 176], [95, 185], [98, 185]] },
  { muscle: 'glutes', view: 'back', main: true, points: [[98, 190], [86, 188], [75, 196], [69, 212], [73, 228], [84, 236], [95, 232], [99, 214]] },
  { muscle: 'hamstrings', view: 'back', main: true, points: [[73, 240], [69, 258], [71, 282], [77, 298], [86, 298], [92, 282], [95, 258], [96, 242], [84, 242]] },
  { muscle: 'calves', view: 'back', main: true, points: [[70, 320], [63, 338], [64, 358], [70, 374], [78, 378], [84, 368], [87, 346], [85, 326], [78, 318]] },
]

const SHAPES = ZONES.map((z) => z.points ? [smooth(z.points), smooth(mirror(z.points))] : [])

/** Abdominaux : les quatre rangées de la sangle, de part et d'autre de la ligne blanche. */
const ABS = [[113, 15], [131, 15], [149, 15], [167, 19]].flatMap(([y, h]) => [89, 101].map((x) => ({ x, y, h })))

/**
 * Schéma du corps, face et dos. Avec {@code onToggle}, chaque groupe musculaire est une case à cocher
 * (clic, ou Espace / Entrée au clavier). Sans, le schéma montre les muscles travaillés, et en plus clair les secondaires.
 */
export function BodyMap({ selected, secondary = [], onToggle, label = 'Muscles travaillés' }: {
  selected: Muscle[]
  secondary?: Muscle[]
  onToggle?: (muscle: Muscle) => void
  label?: string
}) {
  const state = (m: Muscle) => (selected.includes(m) ? 'on' : secondary.includes(m) ? 'near' : '')
  const key = (m: Muscle) => (event: KeyboardEvent) => {
    if (event.key === ' ' || event.key === 'Enter') {
      event.preventDefault()
      onToggle?.(m)
    }
  }
  const view = (v: View, x: number) => (
    <g transform={`translate(${x} 0)`}>
      <ellipse className="body" cx="100" cy="28" rx="15" ry="19" />
      <path className="body" d={SILHOUETTE} />
      {ZONES.map((z, i) => {
        if (z.view !== v) return null
        const interactive = onToggle && z.main
        return (
          <g key={z.muscle} className={`muscle ${state(z.muscle)}`} onClick={onToggle ? () => onToggle(z.muscle) : undefined}
            {...(interactive
              ? { role: 'checkbox', 'aria-checked': selected.includes(z.muscle), 'aria-label': MUSCLES[z.muscle], tabIndex: 0, onKeyDown: key(z.muscle) }
              : { 'aria-hidden': true })}>
            <title>{MUSCLES[z.muscle]}</title>
            {z.center === 'abs' ? ABS.map((r) => <rect key={`${r.x}-${r.y}`} x={r.x} y={r.y} width="10" height={r.h} rx="3" />)
              : z.center ? <path d={z.center} />
                : SHAPES[i].map((d) => <path key={d} d={d} />)}
          </g>
        )
      })}
      <text x="100" y="456" textAnchor="middle">{v === 'front' ? 'Face' : 'Dos'}</text>
    </g>
  )
  const names = selected.map((m) => MUSCLES[m]).join(', ')
  return (
    <figure className="body-map">
      <svg viewBox="0 0 420 464" role={onToggle ? 'group' : 'img'} aria-label={onToggle ? label : `${label} : ${names || 'aucun'}`}>
        {view('front', 0)}
        {view('back', 220)}
      </svg>
      {onToggle && <figcaption>{names ? `${label} : ${names}.` : 'Touche une zone du schéma pour la choisir.'}</figcaption>}
    </figure>
  )
}
