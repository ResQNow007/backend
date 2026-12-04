# Simulateur d'interventions des secouristes

Le simulateur fait apparaître des **secouristes virtuels** autour d'une alerte et les fait **se déplacer jusqu'à elle**. On peut suivre en temps réel, sur la carte de l'application mobile, leur trajet, leur approche et l'ordre de leur arrivée.

Il sert à :

- **démontrer** le parcours complet d'une intervention sans mobiliser de vrais secouristes ni de vrais téléphones ;
- **illustrer** l'usage des fonctions spatiales de PostGIS (`ST_*`) sur un cas concret : tout le mouvement est calculé dans la base de données ;
- **tester** l'affichage cartographique de l'application avec plusieurs secouristes en mouvement.

> Le simulateur est **isolé** : il écrit uniquement dans ses propres tables. Aucun incident réel, aucune affectation et aucune notification ne sont créés ou modifiés.

---

## 1. Technologies utilisées

### Côté backend (dépôt `backend`, incident-service)

| Technologie | Version | Rôle dans le simulateur |
|---|---|---|
| Java | 21 | Langage du service |
| Spring Boot | 4.1.3 | API REST, sécurité, planification des pas de simulation (`@Scheduled`) |
| Spring Data JPA + Hibernate Spatial | — | Accès aux tables ; requêtes SQL spatiales natives |
| JTS (Java Topology Suite) | — | Représentation Java des géométries (`Point`, `LineString`) |
| PostgreSQL | 16.4 | Stockage des simulations |
| **PostGIS** | **3.4.3** | **Tous les calculs géographiques** : génération des départs, itinéraires, déplacement, distances, détection de l'arrivée |
| Kong | 3.6.1 | Passerelle API : expose `/api/v1/simulations` |
| Docker Compose | — | Exécution du service et de la base |

### Côté mobile (dépôt `mobile`)

| Technologie | Version | Rôle dans le simulateur |
|---|---|---|
| React Native + Expo | RN 0.88 / SDK 58 | Écran de simulation |
| TypeScript | 6.0 | Typage des réponses de l'API |
| React Navigation (native stack) | 7 | Accès à l'écran depuis l'espace Admin |
| Axios | 1.x | Appels à l'API (client partagé avec jeton JWT) |
| react-native-webview | 14 | Affichage de la carte dans l'application |
| **Mapbox GL JS** | **3.4** | **Rendu de la carte** : zones, itinéraires, traces, marqueurs animés |

---

## 2. Architecture

```
┌────────────────────── Application mobile (admin) ──────────────────────┐
│  SimulationScreen                                                     │
│   ├─ panneau : cible, paramètres, commandes, liste des secouristes    │
│   └─ WebView Mapbox : zones, itinéraires, traces, marqueurs animés    │
│                                                                       │
│  useSimulation ── interroge l'API toutes les secondes (polling)       │
└────────────────────────────────┬──────────────────────────────────────┘
                                 │ HTTPS + JWT (rôle ADMIN)
                                 ▼
                    Kong  /api/v1/simulations
                                 │
┌────────────────────────────────▼──────────────────────────────────────┐
│  incident-service                                                     │
│   SimulationController ─► SimulationService                           │
│                                 ▲                                     │
│   SimulationEngine ─── chaque seconde : tick() de chaque simulation   │
│                                 │                                     │
│   Repositories ─── requêtes SQL spatiales natives (ST_*)              │
└────────────────────────────────┬──────────────────────────────────────┘
                                 ▼
              PostgreSQL + PostGIS (base resqnow_incident)
              simulation_runs · simulated_responders
```

**Choix de conception : le calcul est dans la base, pas dans Java.** Le service Java orchestre seulement (horloge, états, sécurité). Chaque déplacement est une requête `UPDATE` spatiale exécutée par PostGIS, en **mètres réels** grâce au type `geography` (calcul sur l'ellipsoïde WGS84, et non en degrés).

---

## 3. Modèle de données

### `simulation_runs` : une simulation

| Colonne | Type | Description |
|---|---|---|
| `id` | `uuid` | Identifiant |
| `incident_id` | `uuid` | Incident réel servant de cible (facultatif) |
| `target` | `geometry(Point, 4326)` | Point cible |
| `status` | `varchar` | `RUNNING`, `PAUSED`, `COMPLETED`, `STOPPED` |
| `responders_count` | `int` | Nombre de secouristes (1 à 20) |
| `spawn_radius_m` | `double` | Rayon de la zone de départ |
| `speed_kmh` | `double` | Vitesse moyenne |
| `time_scale` | `double` | Accélération : 1 s réelle = *n* s simulées |
| `approach_radius_m` | `double` | Rayon du périmètre d'approche (500 m par défaut) |
| `arrival_radius_m` | `double` | Distance à laquelle on est « sur place » (25 m par défaut) |
| `simulated_elapsed_s` | `double` | Temps simulé écoulé |

### `simulated_responders` : un secouriste virtuel

| Colonne | Type | Description |
|---|---|---|
| `start_point` | `geometry(Point, 4326)` | Point de départ |
| `route` | `geometry(LineString, 4326)` | Itinéraire prévu (départ → point de passage → cible) |
| `position` | `geometry(Point, 4326)` | Position courante |
| `traveled_path` | `geometry(LineString, 4326)` | Trace réellement parcourue |
| `progress` | `double` | Part de l'itinéraire parcourue (0 à 1) |
| `route_length_m`, `remaining_m`, `distance_to_target_m` | `double` | Distances en mètres |
| `heading_deg` | `double` | Cap (direction du déplacement) |
| `speed_mps` | `double` | Vitesse propre (± 20 % autour de la moyenne) |
| `status` | `varchar` | `EN_ROUTE`, `APPROACHING`, `ARRIVED` |
| `arrival_rank`, `arrived_after_s` | — | Ordre et temps d'arrivée |

**Index :** des index GiST sur `target::geography` et `position::geography` accélèrent les tests de distance (`ST_DWithin`). Ils sont créés au démarrage du service par `SimulationSchemaInitializer`.

---

## 4. Fonctionnement et fonctions spatiales

### 4.1 Création : apparition et itinéraires

À la création, **une seule requête SQL** (`SimulatedResponderRepository.spawnResponders`) place tous les secouristes et calcule leurs itinéraires.

| Étape | Fonctions PostGIS | Explication |
|---|---|---|
| Zone de départ en **couronne** | `ST_Buffer`, `ST_Difference` | Disque de rayon R moins un disque de rayon 0,35 R : personne ne démarre collé à l'incident |
| **Points de départ** aléatoires | `ST_GeneratePoints`, `ST_Dump` | N points tirés au hasard dans la couronne, puis éclatés en lignes |
| **Point de passage** (détour) | `ST_LineInterpolatePoint`, `ST_Project`, `ST_Azimuth` | Le milieu du segment départ → cible est décalé perpendiculairement de 5 à 25 % de la distance, pour imiter un trajet routier |
| **Itinéraire** | `ST_MakeLine` | Ligne départ → passage → cible |
| **Longueurs** | `ST_Length`, `ST_Distance` | Longueur réelle de l'itinéraire et distance à vol d'oiseau |
| **Numérotation** | opérateur KNN `<->` | Secouriste 1 = le plus proche de la cible |
| **Cap initial** | `ST_Azimuth` | Direction vers le point de passage |

### 4.2 Chaque seconde : un pas de simulation

`SimulationEngine` appelle `SimulationService.tick()` pour chaque simulation en cours. Durée simulée du pas : `dt = secondes réelles écoulées × accélération`.

| Étape | Fonctions PostGIS | Explication |
|---|---|---|
| **Avancer** | `ST_LineInterpolatePoint(route::geography, f)` | Nouvelle fraction f = ancienne fraction + (vitesse × dt) / longueur. La position est le point situé à f % de l'itinéraire, mesuré en mètres |
| **Tracer** | `ST_AddPoint` | Ajoute la nouvelle position à la trace parcourue |
| **Orienter** | `ST_Azimuth`, `ST_Equals` | Cap entre l'ancienne et la nouvelle position (inchangé si immobile) |
| **Mesurer** | `ST_Distance` | Distance restante à vol d'oiseau |
| **Approche** | `ST_DWithin` | Dans le périmètre de 500 m → `APPROACHING` |
| **Arrivée** | `ST_DWithin` | À moins de 25 m (ou fin de l'itinéraire) → `ARRIVED`, avec un rang d'arrivée |
| **Fin** | — | Quand tous les secouristes sont arrivés, la simulation passe à `COMPLETED` |

**Précision de l'ordre d'arrivée.** Avec une forte accélération, un pas peut représenter plus d'une minute simulée, et plusieurs secouristes peuvent arriver pendant le même pas. L'instant exact d'arrivée est donc calculé à l'intérieur du pas (`temps avant le pas + distance restante / vitesse`). Le classement reste juste même dans ce cas.

### 4.3 Lecture : envoi des données à la carte

| Fonctions | Usage |
|---|---|
| `ST_X`, `ST_Y` | Coordonnées des positions |
| `ST_AsGeoJSON` | Itinéraires, traces, périmètre d'approche (`ST_Buffer`) et zone de départ, directement exploitables par Mapbox |

---

## 5. API REST

Toutes les routes exigent un jeton JWT avec le rôle **ADMIN**. Base : `/api/v1/simulations` (via Kong, port 8080).

| Méthode | Route | Effet |
|---|---|---|
| `POST` | `/api/v1/simulations` | Crée et lance une simulation |
| `GET` | `/api/v1/simulations` | Liste les 20 dernières simulations |
| `GET` | `/api/v1/simulations/{id}` | État complet (secouristes, géométries) |
| `POST` | `/api/v1/simulations/{id}/pause` | Met en pause |
| `POST` | `/api/v1/simulations/{id}/resume` | Reprend (le temps de pause n'est pas simulé) |
| `POST` | `/api/v1/simulations/{id}/stop` | Arrête |
| `DELETE` | `/api/v1/simulations/{id}` | Supprime la simulation et ses secouristes |

### Créer une simulation

La cible est soit un incident existant (`incidentId`), soit un point (`latitude` et `longitude`). Les autres champs sont facultatifs.

```json
POST /api/v1/simulations
{
  "latitude": 33.9716,
  "longitude": -6.8498,
  "respondersCount": 5,        // 1 à 20, défaut 5
  "spawnRadiusMeters": 3000,   // 300 à 20 000, défaut 3 000
  "speedKmh": 40,              // 5 à 130, défaut 40
  "timeScale": 10,             // 1 à 120, défaut 10
  "approachRadiusMeters": 500, // défaut 500
  "arrivalRadiusMeters": 25    // défaut 25
}
```

### Réponse (extrait)

```json
{
  "id": "518a039e-…",
  "status": "RUNNING",
  "targetLatitude": 33.9716,
  "targetLongitude": -6.8498,
  "simulatedElapsedSeconds": 90.0,
  "enRouteCount": 3, "approachingCount": 1, "arrivedCount": 2,
  "approachPerimeter": { "type": "Polygon", "coordinates": [ … ] },
  "spawnZone": { "type": "Polygon", "coordinates": [ … ] },
  "responders": [
    {
      "label": "Secouriste 1",
      "status": "ARRIVED",
      "latitude": 33.9716, "longitude": -6.8498,
      "headingDeg": 264.0,
      "progress": 1.0,
      "remainingMeters": 0, "traveledMeters": 1015,
      "etaSeconds": null,
      "arrivalRank": 1, "arrivedAfterSeconds": 73,
      "route": { "type": "LineString", "coordinates": [ … ] },
      "traveledPath": { "type": "LineString", "coordinates": [ … ] }
    }
  ]
}
```

### Codes d'erreur

| Code | Cas |
|---|---|
| `400` | Ni `incidentId` ni coordonnées, ou paramètre hors limites |
| `403` | Utilisateur non administrateur |
| `404` | Simulation ou incident introuvable |
| `409` | Action impossible dans l'état courant (par exemple mettre en pause une simulation terminée) |

---

## 6. L'écran mobile

Accès : **onglet Admin → Simuler une intervention**.

**Avant le lancement**

- **Cible :** le centre de la carte (un viseur s'affiche ; on déplace la carte pour viser) ou une alerte active.
- **Paramètres :** nombre de secouristes, rayon de départ, vitesse moyenne, accélération (×1, ×5, ×10, ×30, ×60).

**Pendant la simulation**

- **Carte :**
  - zone de départ (couronne bleue en pointillés) ;
  - périmètre d'approche (disque rouge) ;
  - itinéraires prévus (pointillés gris) ;
  - traces parcourues (traits pleins) ;
  - marqueurs numérotés, avec une flèche indiquant le cap. Leur couleur suit l'état : **bleu** en route, **orange** en approche, **vert** sur place.
- **Mouvement fluide :** l'API renvoie une position par seconde, et la carte anime chaque marqueur entre deux positions.
- **Panneau :**
  - temps simulé, nombre de secouristes sur place, temps de la première arrivée ;
  - pour chaque secouriste : barre de progression, distance et temps restants, puis rang et temps d'arrivée ;
  - boutons Pause, Reprendre, Arrêter et Nouvelle simulation.

### Fichiers

| Fichier | Rôle |
|---|---|
| `src/features/simulation/models/SimulationModels.ts` | Types des requêtes et réponses |
| `src/features/simulation/apis/SimulationApis.ts` | Appels à l'API |
| `src/features/simulation/hooks/useSimulation.ts` | État, suivi chaque seconde, commandes |
| `src/features/simulation/presentation/screens/SimulationScreen.tsx` | Écran et carte Mapbox |
| `src/features/admin/presentation/navigation/AdminNavigator.tsx` | Déclaration de l'écran |
| `src/features/admin/presentation/screens/AdminScreen.tsx` | Entrée « Simuler une intervention » |

---

## 7. Apport du simulateur

### Côté backend

- **Mise en pratique de PostGIS :** le simulateur utilise une quinzaine de fonctions spatiales (`ST_Buffer`, `ST_Difference`, `ST_GeneratePoints`, `ST_Project`, `ST_LineInterpolatePoint`, `ST_AddPoint`, `ST_Azimuth`, `ST_DWithin`, `ST_Length`, `ST_Distance`, `ST_AsGeoJSON`, KNN `<->`…) dans un même scénario cohérent.
- **Calculs exacts en mètres :** tout est fait en `geography` sur l'ellipsoïde WGS84, et non en degrés.
- **Performance :** les tests de distance s'appuient sur des index GiST, et chaque pas met à jour tous les secouristes d'une simulation en une seule requête.
- **Sans risque pour les données réelles :** tables dédiées, aucun effet sur les incidents, les affectations ou les notifications.
- **Démonstrations et tests :** on peut rejouer un scénario d'intervention à volonté, avec n'importe quel nombre de secouristes, sans vrais appareils.
- **Réutilise l'existant :** sécurité JWT, gestion des erreurs, passerelle Kong et base de l'incident-service.

### Côté mobile

- **Visualisation du parcours complet d'une intervention :** départ, trajet, approche, arrivée.
- **Rendu direct des résultats PostGIS :** les géométries GeoJSON produites par la base sont affichées telles quelles par Mapbox, sans recalcul côté téléphone.
- **Suivi en temps réel :** positions, distances et temps d'arrivée mis à jour chaque seconde, avec animation fluide.
- **Outil de démonstration pour les administrateurs,** intégré à l'espace Admin existant.
- **Base pour la suite :** la même carte pourra afficher le suivi des vrais secouristes (`responder_missions`), qui utilise déjà `ST_AddPoint` et `ST_Length`.

---

## 8. Lancer et tester

### Démarrer le backend

Depuis `backend/` :

```powershell
docker compose --env-file infra/.env -f infra/compose.yaml up -d --build --wait
```

Si Expo tourne déjà sur la même machine, il occupe le port 8081, qui est aussi celui d'auth-service. Ajoutez `AUTH_PORT=8091` dans `infra/.env`.

### Lancer l'application

Depuis `mobile/`, avec `EXPO_PUBLIC_API_URL` et `EXPO_PUBLIC_MAPBOX_TOKEN` renseignés dans `.env` :

```powershell
npx expo start -c
```

Connectez-vous avec un compte **admin**, puis ouvrez **Admin → Simuler une intervention**.

### Tester l'API seule

```bash
# 1. Obtenir un jeton admin
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"<admin>","password":"<mot de passe>","deviceId":"test","platform":"WEB"}'

# 2. Lancer une simulation
curl -X POST http://localhost:8080/api/v1/simulations \
  -H "Authorization: Bearer <jeton>" -H "Content-Type: application/json" \
  -d '{"latitude":33.9716,"longitude":-6.8498,"respondersCount":5,"timeScale":30}'

# 3. Suivre son état
curl http://localhost:8080/api/v1/simulations/<id> -H "Authorization: Bearer <jeton>"
```

---

## 9. Limites et pistes d'évolution

- **Itinéraires simplifiés :** un seul point de passage, pas de réseau routier. Une évolution possible est le calcul d'itinéraires sur un vrai réseau, avec pgRouting et des données OpenStreetMap.
- **Rafraîchissement par interrogation (polling) :** l'application interroge l'API chaque seconde. Le WebSocket existant (`/api/v1/realtime`) pourrait pousser les positions à la place.
- **Mono-instance :** l'horloge de simulation suppose une seule instance de l'incident-service. Avec plusieurs instances, il faudrait un verrou (par exemple ShedLock).
- **Création des tables par Hibernate :** Flyway est désactivé dans ce service, donc les tables sont créées par Hibernate (`ddl-auto=update`). Une migration `V5__simulation.sql` serait plus propre si Flyway est réactivé.
- **Simulation déconnectée du flux réel :** une option pourrait faire « accepter » l'incident par les secouristes simulés, pour tester aussi les notifications.
