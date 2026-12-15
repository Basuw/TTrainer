# Coach IA — plan

Objectif : un coach dans l'app qui connaît le plan, les courses, les ressentis et la montre, qui répond aux questions et **modifie lui-même les séances à venir**, sans jamais sortir des règles du moteur.

## Ce qui existe (v1)

- **Chat** (`/coach`) : l'athlète écrit, le coach répond et peut agir sur le plan.
- **Outils du coach** (`backend/.../coach/CoachTools.java`) : `list_workouts`, `move_workout`, `add_workout`, `update_workout`, `remove_workout`. Chaque outil passe par `PlanService`, avec les mêmes vérifications que l'interface.
- **Garde-fous** :
  - pas plus de 8 semaines à l'avance ;
  - 15 changements au plus par message ;
  - pas de course ni de séance déjà faite ;
  - zones Z1 à Z5 seulement, 8 h par séance au maximum ;
  - 20 messages par 15 minutes et par utilisateur.

  Une erreur d'outil est renvoyée au modèle, qui corrige sa demande.
- **Contexte envoyé à chaque message** (`CoachContext.java`) : profil, activités fixes, courses à venir, 5 derniers résultats, séances de J-14 à J+28 avec leurs identifiants et ressentis, activités de montre des 14 derniers jours.
- **Ressenti après séance** : effort de 1 à 10, forme de 1 à 5, note. Un bouton « En parler au coach » ouvre le chat avec un brouillon.
- **Séances ajoutées ou déplacées** (par l'athlète ou le coach) : marquées `origin` et `locked`. Un recalcul du plan les garde.
- **Historique** : il est stocké (`coach_message`) avec les changements faits. Les 20 derniers messages sont renvoyés au modèle. L'athlète peut effacer la conversation, et l'historique figure dans l'export RGPD.

## Choix techniques

- **API Messages de Claude, boucle d'outils sur notre serveur** (pas Managed Agents). Raisons :
  - les outils écrivent dans notre base ;
  - il faut pouvoir passer à Gemini sans tout refaire.
- **Fournisseur interchangeable** : interface `CoachModel`, avec l'implémentation `ClaudeCoachModel`. Gemini = une seconde implémentation, choisie dans `CoachConfig`.
- **Modèle** : `claude-opus-5-5`, effort `medium`, réglable par `AI_MODEL`.
- **Fallback côté serveur activé** (`fallbacks: default`) : si un filtre de sécurité refuse la réponse, l'API réessaie sur un autre modèle.
- **Cache** sur le prompt système et les outils : les messages suivants coûtent moins cher.
- **Sans clé `ANTHROPIC_API_KEY`**, le coach est désactivé ; le reste de l'app fonctionne.

## Coût estimé

Ordre de grandeur, à mesurer en réel : 5 à 15 centimes par message, selon le nombre de changements faits. Le prix est de 4 $ par million de tokens en entrée et 20 $ en sortie. Le contexte du plan est la plus grosse part.

Leviers si besoin :
- passer à `claude-sonnet-5-5` ;
- baisser l'effort à `low` ;
- réduire la fenêtre de séances envoyée ;
- résumer l'historique.

## Étapes suivantes

1. **Réaction au ressenti** : après un ressenti très dur (effort ≥ 9 ou forme ≤ 2), proposer un ajustement en un clic. Le coach propose, l'athlète valide.
2. **Bilan de semaine** : chaque lundi, un message court du coach (volume fait / prévu, points d'attention).
3. **Données de montre dans les décisions** : rapprocher les activités importées des séances prévues (fait / pas fait automatique, allures réelles), puis COROS en direct (MCP OAuth).
4. **Gemini** : `GeminiCoachModel` + `ttrainer.ai.provider=gemini`. Mêmes outils, même contexte.
5. **Nutrition et sommeil** : nouveaux outils et nouvelles données de contexte, branchés comme modules (`frontend/src/modules.tsx`).
6. **Suivi des coûts** : journaliser `usage` (tokens, cache) par message, avec une limite mensuelle par utilisateur pour une app publique.
