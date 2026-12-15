# Méthode d'entraînement de TTrainer

Ce document est la référence du moteur de plan (`backend/.../engine/`) et du coach IA. Il décrit **comment un coach construit la saison**, puis **les bases scientifiques** qui justifient chaque règle. Le moteur reste déterministe : mêmes entrées, même plan.

## 1. La logique du coach

### 1.1 Les entrées

| Entrée | Rôle |
|---|---|
| Niveau **par sport** (course, vélo, natation, renforcement) | Choisit la difficulté des séances de ce sport : nombre de répétitions, durée des efforts, récupérations. |
| Volume actuel / volume maximum | Point de départ de la charge et plafond. |
| **Forme actuelle** : volume actuel comparé au pic visé pour la course | Une forme basse allonge le foncier et retarde le travail intense. Une forme haute arrive plus vite au spécifique. |
| Repères : course récente (VDOT), FTP, CSS, FC max | Allures, watts et fréquences cardiaques de chaque zone. Sans repère, la séance se règle au ressenti. |
| Courses A / B / C | Les courses A structurent les cycles. Les B et C s'insèrent avec quelques jours protégés autour. |

### 1.2 Les phases et ce qu'on y cherche

| Phase | But | Intensité | Séances types |
|---|---|---|---|
| **Reprise** (après une course) | Récupérer, puis relancer doucement. | Facile uniquement. Quelques accélérations la dernière semaine. | Footings et sorties souples courts, natation technique, renforcement léger. |
| **Foncier** | Moteur aérobie, solidité, technique. | 85-90 % facile. Travail court et vif, peu acide. | Côtes courtes, fartlek, footing progressif, lignes droites ; vélo force et vélocité ; natation éducatifs + endurance. |
| **Développement** | Élever le seuil et la VO2max. | ~80 % facile, 2 séances clés par semaine au maximum. | Seuil fractionné puis continu, 30/30, intervalles longs, côtes longues ; vélo sweet spot → seuil → PMA ; natation au seuil (CSS). |
| **Spécifique** | Préparer le jour J : allure, durée, ravitaillement. | Le travail le plus proche de la course. | Blocs à allure course de plus en plus longs, séances mixtes, sortie longue avec allure course, enchaînements vélo-course. |
| **Affûtage** | Arriver frais sans perdre la forme. | Volume −30 à −55 %, l'intensité est gardée. | Rappels courts à allure course, efforts vifs avec récupération complète, footings + lignes droites. |
| **Semaine de course** | Fraîcheur. | Très peu. | Un rappel d'allure en début de semaine, du facile, un réveil musculaire la veille. |

La même case du plan (« séance de qualité course à pied ») donne donc **des séances différentes selon la phase**. Un 6 × 1 min en foncier devient 4 × 8 min au seuil en développement, puis 3 × 3 km à allure semi en spécifique, puis 3 × 1 km à allure semi en affûtage.

### 1.3 Progression dans la phase

Chaque séance clé a une **échelle de progression**. Semaine après semaine dans une même phase, elle augmente : d'abord le nombre de répétitions, puis leur durée, et enfin elle réduit la récupération. La semaine allégée (une sur quatre) fait redescendre d'un cran. Exemple, seuil course pour un niveau intermédiaire :

- Semaine 1 : 4 × 6 min, récupération 2 min.
- Semaine 2 : 4 × 8 min, récupération 2 min.
- Semaine 3 : 3 × 12 min, récupération 2 min 30.
- Semaine 4 : 2 × 18 min, récupération 3 min.

Les séances d'une même semaine se répondent : elles ne travaillent pas deux fois la même qualité. En développement, une semaine à deux séances clés associe toujours un seuil et une VO2max.

### 1.4 Le niveau, sport par sport

| | Débutant | Intermédiaire | Confirmé |
|---|---|---|---|
| Course | Alternance course-marche si le volume est très bas. Efforts courts (≤ 6 min). Récupérations longues. Une séance clé par semaine. | Échelles standard. | Blocs plus longs, récupérations courtes, séances mixtes, finish rapide en sortie longue. |
| Vélo | Endurance + force, tempo modéré. | Sweet spot, seuil, PMA. | Over-unders, seuil long, PMA courte. |
| Natation | Séries de 50 m, beaucoup d'éducatifs, repos 20-30 s. | Séries de 100-200 m à la CSS. | Séries de 200-400 m, repos courts, allure course longue. |
| Renforcement | Poids du corps, technique. | Charges modérées. | Charges lourdes et pliométrie. |

### 1.5 Les règles qui ne bougent pas

- Jamais deux séances dures le même jour ou deux jours de suite dans le même sport. Le placement cherche le meilleur espacement.
- Une semaine allégée toutes les quatre. La charge augmente de 7 % au plus par semaine et ne dépasse jamais le maximum déclaré.
- Pas de séance dure dans les 3 jours avant et les 6 jours après une course A.
- Le renforcement s'allège à l'approche de la course et disparaît la semaine de course.
- Une activité fixe intense (match, club) remplace une séance de qualité.

## 2. Les bases scientifiques

| Règle du moteur | Source |
|---|---|
| Allures de course par zone, prédiction des temps (VDOT) | J. Daniels, *Daniels' Running Formula* (3ᵉ éd., 2014). |
| ~80 % du volume en facile, peu de « zone grise » | S. Seiler, *What is best practice for training intensity distribution in endurance athletes?* (IJSPP, 2010) ; Stöggl & Sperlich (2014). |
| Zones de puissance vélo en % de FTP | A. Coggan & H. Allen, *Training and Racing with a Power Meter*. |
| Natation à partir de la CSS | Wakayoshi et al. (1992) ; méthode Swim Smooth. |
| Affûtage : −40 à −60 % de volume, intensité gardée, 8 à 14 jours | I. Mujika & S. Padilla (2003) ; Bosquet et al., méta-analyse (2007). |
| Progression de charge prudente, semaine allégée | Gabbett, *The training–injury prevention paradox* (BJSM, 2016). Le ratio charge aiguë / chronique est discuté depuis, mais une hausse lente reste la règle prudente. |
| Périodisation foncier → développement → spécifique | Bompa (périodisation classique), Issurin (blocs, 2010). |
| Renforcement lourd et pliométrie pour l'économie de course | Rønnestad & Mujika (2014) ; Blagrove et al., revue (2018). |
| 30/30 et intervalles courts accessibles | V. Billat (2001). |
| Sweet spot et over-unders | Pratique de coaching vélo, dérivée des zones Coggan. |

## 3. Où c'est dans le code

- `engine/SessionLibrary.java` : la bibliothèque des séances par sport, phase et niveau, avec leurs échelles de progression.
- `engine/PlanEngine.java` : les phases, la forme actuelle (répartition foncier / développement), le rang de la semaine dans sa phase et le placement.
- `engine/WorkoutFactory.java` : la construction des séances (échauffement, corps de séance, retour au calme) et les cibles de chaque zone.
- `coach/CoachContext.java` : le résumé de ces règles donné au coach IA, pour que ses modifications respectent la même méthode.

## 4. Ce qui viendra

- Adapter le plan au **ressenti réel** (effort ≥ 9/10 répété, forme basse) : le coach IA le fait déjà au cas par cas. Le moteur le fera ensuite de façon systématique.
- Ajouter les **données de montre** : le volume réellement fait et la dérive cardiaque.
- Ajouter de nouveaux sports (trail, aviron, ski de fond) : une entrée de plus dans la bibliothèque, avec les mêmes phases.
