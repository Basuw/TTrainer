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
- 48 h au moins entre deux séances dures. Une séance clé par semaine pour 3 séances, deux à partir de 4.

### 1.6 Les allures cibles

Les séances de piste se donnent **en distance** (400 m, 1000 m, 3000 m) avec une allure précise, calculée depuis la course récente (modèle VDOT). Sans chrono, la durée est estimée et la séance se règle au ressenti.

| Allure | Repère | Usage |
|---|---|---|
| Vitesse (« R ») | allure 1500 m | 200 m : économie de course, foulée |
| VMA | allure 3000 m (~95-100 % VMA) | 30/30, 400 m, pyramide VMA |
| Allure 5 km | ~92-95 % VMA | 1000 m, spécifique 5 km |
| Allure 10 km | ~88-90 % VMA | 1000 m et pyramide spécifiques 10 km |
| Seuil | allure tenue 1 h (~85 % VMA) | seuil fractionné, pyramide au seuil, seuil continu |
| Allure semi / marathon | allure du jour J (objectif, ou prédiction) | 3 × 3000 m, blocs allure marathon, sortie longue spécifique |

### 1.7 Les séances par objectif

La place de chaque type de séance suit le principe « du général au spécifique » : **VMA et vitesse en début de préparation, seuil au milieu, allure de course à la fin**. Chaque liste alterne une séance « vitesse / VMA » et une séance « seuil » : une semaine à deux séances clés en a toujours une de chaque.

| Objectif | Foncier | Développement | Spécifique |
|---|---|---|---|
| 5 km, 10 km, triathlon S/M | 30/30, côtes courtes, 200 m, fartlek pyramide, tempo | 400 m VMA, seuil, pyramide VMA (200→800→200 m), 1000 m allure 5 km, côtes longues, seuil + vitesse | 1000 m allure 5 / 10 km, pyramide allure 10 km, 400 m, seuil |
| Semi, triathlon L | côtes courtes, fartlek pyramide, 30/30, tempo | seuil, 1000 m, pyramide au seuil (3-5-7-5-3 min), côtes longues, intervalles longs | 3 × 3000 m allure semi, seuil, blocs allure semi, pyramide au seuil |
| Marathon, triathlon XL | côtes courtes, fartlek pyramide, tempo, 200 m | seuil, pyramide au seuil, seuil continu, intervalles longs, côtes longues | blocs allure marathon (2-3 × 20-25 min), seuil long, sortie longue avec allure marathon |

Un débutant a des listes plus courtes, sans les séances les plus dures (seuil + vitesse, pyramide VMA longue).

### 1.8 La durée de la préparation

| Semaines d'entraînement (hors affûtage) | Répartition |
|---|---|
| 3 ou moins | Tout en spécifique : on prépare la course, on ne construit plus. |
| 4 à 7 | Foncier réduit (supprimé si la forme est bonne), développement ~40 %, spécifique ≥ 2 semaines. |
| 8 à 13 | Foncier 30-50 % selon la forme, développement ~30 %, spécifique le reste. |
| 14 et plus | Le surplus va au foncier : le spécifique est plafonné (6 semaines sur 5-10 km, 8 sur semi et marathon). |

Affûtage, semaine de course comprise : 2 semaines du 5 km au semi (et triathlon S/M), 3 pour le marathon. Durées conseillées : 6 semaines pour un 5 km, 8 pour un 10 km, 12 pour un semi, 14 et plus pour un marathon ; en dessous, le plan prévient.

### 1.9 Temps disponible et objectifs réalisables

- **Le nombre de séances est une cible.** Chaque séance a une durée minimale : sortie longue 50 min, fractionné 45 min (assez pour un vrai échauffement), footing 30 min, sortie longue vélo 75 min, vélo de qualité 50 min, vélo facile 45 min, natation 30 min (un quart de moins en semaine allégée, en affûtage et la semaine de course). Si la semaine n'a pas le temps pour toutes, les moins utiles sautent : footing en plus d'abord, la sortie longue en dernier. Elles reviennent à mesure que le volume monte.
- **Le temps de la semaine couvre tout** : renforcement et natation / vélo d'un coureur compris, qui en prennent au plus un quart. Les activités fixes de course, vélo et natation comptent dans leur sport.
- **Temps maximum** : refusé s'il ne permet pas de faire toutes les séances voulues à leur durée minimale.
- **Objectif** : le temps visé est comparé au temps prédit par ton meilleur niveau (course de référence ou résultat des 12 derniers mois ; en triathlon, natation par la CSS, vélo par la FTP ou le niveau, course par le VDOT ralenti). Progrès possible pendant la préparation : 0,4 % par semaine, 10 % au plus, réduit si ton temps maximum est loin du volume conseillé. Facile (plus lent que ton niveau), réalisable, ambitieux, impossible (refusé). Sous 60 % du volume conseillé pour finir le format, l'objectif est impossible.

### 1.10 Le bilan de chaque semaine

À la première ouverture de la semaine, l'app fait le bilan de la semaine passée : séances du plan faites (cochées, ou une activité de la montre du même sport le même jour), minutes faites, forme moyenne notée.

| Semaine passée | Semaine qui commence |
|---|---|
| Moins de la moitié des minutes faites, ou forme moyenne de 2/5 ou moins | Allégée de 20 %, sans progression |
| Moins de 80 % des minutes, ou forme moyenne sous 3/5 | Même volume, sans progression |
| Sinon | Progression normale (+7 %) |

Le réglage reste enregistré : la suite du plan repart de ce volume, et l'indicateur de faisabilité en tient compte. Pour un abonné, le coach relit ensuite la semaine qui vient (un appel, changements limités aux 7 prochains jours) et écrit un mot dans le chat.

### 1.11 La forme, la récupération et la douleur (sans IA)

Calcul dans `engine/Form.java`, affiché sur Aujourd'hui et dans la rubrique Santé.

- **Charge d'une séance** = minutes × effort ressenti de 1 à 10 (sRPE de Foster). Sans note : effort estimé d'après le type de séance (facile 3, sortie longue 5, qualité 7…) ou, pour une activité de la montre, d'après la FC moyenne / FC max.
- **Habitude** = moyenne glissante de la charge sur 42 jours ; **fatigue** = sur 7 jours (Banister). Rapport fatigue / habitude au-delà de 1,3 : la charge monte trop vite, risque de blessure (Gabbett 2016).
- **Score de 0 à 100** : 60 quand la charge est stable, plus haut quand la fatigue baisse, plus bas quand elle grimpe ; −15 si la dernière forme notée est « fatigué » ou pire, −10 si la récupération n'est pas finie.
- **États** : pas encore jugée (moins de 2 semaines d'entraînement), frais (≥ 75), en forme, fatigue présente (rapport > 1,3 ou score < 50), fatigue élevée (rapport > 1,5 ou score < 30).
- **Récupération** : environ 1 h par 10 points de charge (45 min facile ≈ 13 h, 1 h de fractionné ≈ 42 h), plafonnée à 4 jours, +25 % quand la fatigue dépasse nettement l'habitude.
- **Conseil du jour** : pour chaque séance du jour, selon le type et l'état (ex. fatigue élevée : remplacer l'intensité par de la zone 2 ou décaler d'1 à 2 jours). Une douleur notée dans les 3 derniers jours passe avant : 7/10 et plus, pas de séance ; 4 à 6, facile seulement ; moins, à surveiller.
- **Douleur** : notée après la séance (zone + intensité 0 à 10), suivie 90 jours dans Santé ; une même zone touchée 3 fois appelle l'avis d'un professionnel de santé.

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
| Séances types (400 m, 1000 m, pyramides, 3 × 10 min seuil, 3 × 3000 m allure semi, 2-3 × 20-25 min allure marathon), 48 h entre séances dures | [marathons.com](https://www.marathons.com/fr/conseils/fractionne-course-a-pied-seances_n82m), [Campus Coach 10 km](https://www.campus.coach/blog/seances-fractionne-pour-10km), [Campus Coach plan](https://www.campus.coach/blog/fonctionnement-plan-dentrainement), [U-Run pyramide](https://u-run.fr/14569-osez-le-fractionne-pyramidal). |
| VMA tôt, seuil au milieu, allure spécifique à la fin ; marathon : seuil puis allure marathon | Pfitzinger & Douglas, *Advanced Marathoning* ; [Campus Coach semi](https://www.campus.coach/blog/seance-semi-marathon-meilleurs-tips) ; Canova (blocs spécifiques). |
| Durée des phases selon la durée de préparation | [COROS, périodisation](https://coros.com/stories/coros-coaches/c/periodization-how-coros-uses-phases-to-build-training-plans) ; TrainerRoad. |

## 3. Où c'est dans le code

- `engine/SessionLibrary.java` : la bibliothèque des séances par sport, phase et niveau, avec leurs échelles de progression.
- `engine/PlanEngine.java` : les phases, la forme actuelle (répartition foncier / développement), le rang de la semaine dans sa phase et le placement.
- `engine/WorkoutFactory.java` : la construction des séances (échauffement, corps de séance, retour au calme) et les cibles de chaque zone.
- `coach/CoachContext.java` : le résumé de ces règles donné au coach IA, pour que ses modifications respectent la même méthode.

## 4. Ce qui viendra

- Adapter le plan au **ressenti réel** (effort ≥ 9/10 répété, forme basse) : le coach IA le fait déjà au cas par cas. Le moteur le fera ensuite de façon systématique.
- Ajouter les **données de montre** : le volume réellement fait et la dérive cardiaque.
- Ajouter de nouveaux sports (trail, aviron, ski de fond) : une entrée de plus dans la bibliothèque, avec les mêmes phases.
