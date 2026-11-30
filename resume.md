# ResQNow — Synthèse Technique du Backend

> Ce document résume l'architecture globale, les microservices, les modèles de données, les routes API et les règles de gestion du backend ResQNow.  
> **Objectif :** Servir de référence directe pour les implémentations côté frontend sans avoir à réanalyser l'intégralité du code source du backend.

---

## 1. Architecture Globale & Infrastructure

```
                   [ Mobile App (Expo / React Native) ]
                                    │
                                    ▼  (Port 8000 / 8080)
                       ┌─────────────────────────┐
                       │    Kong API Gateway     │
                       └────────────┬────────────┘
         ┌──────────────────────────┼──────────────────────────┐
         ▼                          ▼                          ▼
┌──────────────────┐      ┌──────────────────┐      ┌──────────────────┐
│   auth-service   │      │ incident-service │      │geolocation-servic│
│    (Port 8081)   │      │    (Port 8082)   │      │    (Port 8083)   │
└────────┬─────────┘      └────────┬─────────┘      └────────┬─────────┘
         │                         │                         │
         ├─────────────────────────┴─────────────────────────┤
         ▼                                                   ▼
┌─────────────────────────────────┐               ┌──────────────────┐
│  PostgreSQL (PostGIS 16-3.4)    │               │  Redis (7-alpine)│
│  - resqnow_auth                 │               │  Sessions / OTP  │
│  - resqnow_incident             │               └──────────────────┘
│  - resqnow_geolocation          │
└─────────────────────────────────┘
```

* **Gateway (Kong 3.6)** : Centralise le routage public et gère les headers CORS (`Authorization`, `X-Device-Id`, `X-Platform`, `X-Device-Name`).
* **Authentification & Sécurité** : Tokens JWT (HMAC-SHA256) émis par `auth-service`, validés par `incident-service` et `geolocation-service` via la même clé secrète partagée (`JWT_SECRET`).
* **Base de données** : PostgreSQL avec l'extension **PostGIS** pour les calculs géospatiaux (points, distances, rayons de recherche).

---

## 2. Microservice : `auth-service`

* **Port local :** `8081` | **Base URL Kong :** `/api/v1/auth`, `/api/v1/users`, `/api/v1/sessions`
* **Base de données :** `resqnow_auth` + Redis pour sessions et refresh tokens.
* **Statut frontend :** ✅ **Déjà intégré dans le mobile** (Register, Login, Refresh, Me, Logout).

### Principaux Endpoints
| Méthode | Route | Rôle requis | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Public | Inscription (email, password, fullName, phone, role) |
| `POST` | `/api/v1/auth/login` | Public | Connexion (email, password) $\rightarrow$ renvoie `accessToken` + `refreshToken` |
| `POST` | `/api/v1/auth/refresh` | Public | Renouvellement de token avec `refreshToken` |
| `POST` | `/api/v1/auth/logout` | Authentifié | Révocation du refresh token |
| `POST` | `/api/v1/auth/social` | Public | Authentification sociale (Google, Facebook, Apple) |
| `GET` | `/api/v1/users/me` | Authentifié | Profil de l'utilisateur connecté |
| `GET` | `/api/v1/users/{id}` | Authentifié | Profil d'un utilisateur par son ID |

### Rôles Utilisateurs
* `ROLE_USER` (ou `USER`) : Citoyen / Témoin demandant de l'aide.
* `ROLE_RESPONDER` (ou `RESPONDER`) : Secouriste / Intervenant d'urgence.
* `ROLE_ADMIN` (ou `ADMIN`) : Administrateur système.

---

## 3. Microservice : `geolocation-service`

* **Port local :** `8083` | **Base URL Kong :** `/api/v1/locations`, `/api/v1/responders`
* **Base de données :** `resqnow_geolocation` (PostGIS activé).
* **Statut frontend :** ✅ **Intégré dans le mobile (`features/geolocation/`)**.

### Modèles de données & Tables
* **`UserLocation` (`user_locations`)** :
  * `user_id` (UUID, clé primaire)
  * `location` (`geography(Point, 4326)`) : Coordonnées GPS (longitude, latitude).
  * `accuracy` (`double`) : Précision GPS en mètres.
  * `updated_at` (`Instant`) : Horodatage de la dernière position.
* **`ResponderAvailability` (`responder_availability`)** :
  * `responder_id` (UUID, clé primaire)
  * `is_available` (`boolean`) : Disponibilité du secouriste à recevoir des alertes.
  * `updated_at` (`Instant`)

### Endpoints Disponibles
| Méthode | Route | Rôle requis | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/locations` | Authentifié | Met à jour la position GPS de l'utilisateur connecté |
| `GET` | `/api/v1/locations/me` | Authentifié | Récupère la dernière position enregistrée de l'utilisateur |
| `GET` | `/api/v1/locations/responders/nearby` | `USER`, `RESPONDER`, `ADMIN` | Liste les secouristes disponibles dans un rayon géographique (inclut `latitude`, `longitude`) |
| `PATCH` | `/api/v1/responders/availability` | `RESPONDER` | Active ou désactive la disponibilité du secouriste |

### Formats des DTOs

#### Mise à jour de position : `POST /api/v1/locations`
```json
// Request
{
  "latitude": 48.8566,
  "longitude": 2.3522,
  "accuracy": 15.0
}

// Response (200 OK)
{
  "userId": "uuid",
  "latitude": 48.8566,
  "longitude": 2.3522,
  "accuracy": 15.0,
  "updatedAt": "2026-11-30T01:00:00Z"
}
```

#### Disponibilité secouriste : `PATCH /api/v1/responders/availability`
```json
// Request
{
  "available": true
}

// Response (200 OK)
{
  "responderId": "uuid",
  "available": true,
  "updatedAt": "2026-11-30T01:00:00Z"
}
```

#### Recherche secouristes proches : `GET /api/v1/locations/responders/nearby`
* **Query Params :**
  * `latitude` (obligatoire, ex: 48.8566)
  * `longitude` (obligatoire, ex: 2.3522)
  * `radiusKm` (optionnel, défaut `1`)
  * `progressive` (optionnel `boolean`, cherche progressivement dans `[1, 3, 5, 10]` km)
```json
// Response (200 OK)
{
  "radiusKm": 5.0,
  "responders": [
    {
      "responderId": "uuid-responder-1",
      "distanceMeters": 450.2
    }
  ]
}
```

---

## 4. Microservice : `incident-service`

* **Port local :** `8082` | **Base URL Kong :** `/api/v1/incidents`
* **Base de données :** `resqnow_incident` (PostGIS activé pour la recherche géographique d'incidents).
* **Statut frontend :** ✅ **Intégré dans le mobile (`features/incidents/`)**.

### Énumérations & Cycle de Vie

#### Statuts d'un Incident (`IncidentStatus`)
1. **`SEARCHING`** : Incident créé par l'utilisateur, en recherche de secouristes à proximité.
2. **`IN_PROGRESS`** : Au moins un secouriste a accepté l'incident.
3. **`RESOLVED`** : L'incident a été résolu (par le créateur ou un secouriste intervenant).
4. **`CANCELLED`** : L'incident a été annulé par son créateur ou un administrateur.

#### Statuts d'un Secouriste sur un Incident (`ResponderStatus`)
* Transitions autorisées :  
  `ACCEPTED` $\rightarrow$ `EN_ROUTE` $\rightarrow$ `ARRIVED`  
  *(Tout statut peut aussi basculer vers `WITHDRAWN` en cas de désistement)*

### Modèles de données & Tables
* **`Incident` (`incidents`)** :
  * `id` (UUID), `user_id` (UUID créateur)
  * `description` (String, max 2000 car.)
  * `latitude` (double), `longitude` (double)
  * `status` (`IncidentStatus` : SEARCHING, IN_PROGRESS, RESOLVED, CANCELLED)
  * `created_at`, `resolved_at`
* **`IncidentResponder` (`incident_responders`)** :
  * `incident_id` (UUID), `responder_id` (UUID)
  * `status` (`ResponderStatus` : ACCEPTED, EN_ROUTE, ARRIVED, WITHDRAWN)
  * `accepted_at`, `arrived_at`, `version` (optimistic lock)
* **`IncidentDecline` (`incident_declines`)** :
  * Historise les refus des secouristes pour éviter de leur réassigner le même incident.

### Endpoints Disponibles
| Méthode | Route | Rôle requis | Description |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v1/incidents` | Authentifié | Déclarer un incident / Alerte SOS |
| `GET` | `/api/v1/incidents/my` | Authentifié | Liste des incidents créés par l'utilisateur connecté |
| `GET` | `/api/v1/incidents/{id}` | Authentifié (créateur/secouriste) | Détail d'un incident |
| `GET` | `/api/v1/incidents/{id}/responders` | Authentifié | Liste des secouristes ayant accepté l'incident |
| `PATCH` | `/api/v1/incidents/{id}/cancel` | Créateur ou Admin | Annule l'incident |
| `PATCH` | `/api/v1/incidents/{id}/resolve` | Créateur ou Secouriste | Marque l'incident comme résolu |
| `GET` | `/api/v1/incidents/nearby` | `RESPONDER`, `ADMIN` | Liste des incidents actifs proches (`latitude`, `longitude`, `radiusKm`) |
| `POST` | `/api/v1/incidents/{id}/accept` | `RESPONDER` | Accepte d'intervenir sur l'incident |
| `POST` | `/api/v1/incidents/{id}/decline` | `RESPONDER` | Décline l'incident |
| `PATCH` | `/api/v1/incidents/{id}/responders/status` | `RESPONDER` | Met à jour son état (`EN_ROUTE`, `ARRIVED`, `WITHDRAWN`) |

### Formats des DTOs

#### Déclaration d'incident (SOS) : `POST /api/v1/incidents`
```json
// Request
{
  "latitude": 48.8566,
  "longitude": 2.3522,
  "description": "Malaise sur la voie publique, personne inconsciente" // optionnel
}

// Response (201 Created)
{
  "id": "uuid-incident",
  "userId": "uuid-user",
  "description": "Malaise sur la voie publique...",
  "latitude": 48.8566,
  "longitude": 2.3522,
  "status": "SEARCHING",
  "createdAt": "2026-11-30T01:10:00Z",
  "resolvedAt": null
}
```

#### Mise à jour du statut d'intervention : `PATCH /api/v1/incidents/{id}/responders/status`
```json
// Request
{
  "status": "EN_ROUTE" // ou "ARRIVED", "WITHDRAWN"
}

// Response (200 OK)
{
  "id": "uuid-responder-row",
  "incidentId": "uuid-incident",
  "responderId": "uuid-responder",
  "status": "EN_ROUTE",
  "acceptedAt": "2026-11-30T01:10:00Z",
  "arrivedAt": null
}
```

---

## 5. Guide d'Intégration Frontend Réalisé

### État d'avancement des fonctionnalités :

* [x] **1. Services Docker Compose activés & connectés** :
  * `incident-service` (8082), `geolocation-service` (8083), `auth-service` (8081), `kong` (8080), `postgres-resqnow` (5432), `redis` (6379).
  * Hibernate configuré en `ddl-auto=update` pour la création automatique des tables manquantes.
* [x] **2. Géolocalisation Mobile (`features/geolocation/`)** :
  * Intégration d'`expo-location` : permissions GPS, coordonnées temps réel, suivi en arrière-plan.
  * Synchronisation de la position avec `POST /api/v1/locations`.
  * Hook `useResponderAvailability` avec `PATCH /api/v1/responders/availability`.
* [x] **3. Bouton SOS & Déclaration d'Incidents (`HomeScreen`)** :
  * Bouton SOS rapide créant un incident avec coordonnées GPS réelles.
  * Modal `CreateIncidentModal` pour préciser l'urgence et la description.
  * Modal `NearbyRespondersModal` pour voir les secouristes disponibles et la distance.
  * **Interrupteur de disponibilité secouriste déplacé sur `HomeScreen`** (accessible directement pour les secouristes).
* [x] **4. Gestion Complète des Incidents (`features/incidents/`)** :
  * Onglet Incidents (`IncidentsScreen`) avec données réelles de l'API.
  * Vue dédiée pour les utilisateurs normaux (`Mes alertes`) et secouristes (`Toutes / À proximité`).
  * Modal de détail `IncidentDetailModal` avec actions complètes selon le rôle :
    * Secouriste : Accepter (`accept`), Décliner (`decline`), En route (`EN_ROUTE`), Arrivé (`ARRIVED`), Résolu (`resolve`).
    * Créateur : Annuler l'alerte (`cancel`), Marquer comme résolu (`resolve`).
* [x] **5. Onglet Carte Interactive Mapbox (`MapScreen`)** :
  * Carte interactive propulsée par Mapbox GL JS via WebView (compatible Expo Go).
  * **Secouristes disponibles** : Marqueurs verts avec pulsation.
  * **Incidents non résolus** :
    * `SEARCHING` (en attente) : Marqueurs rouges clignotants.
    * `IN_PROGRESS` (en cours de secours) : Marqueurs bleus avec pulsation.
  * Marqueur bleu central pour la position de l'utilisateur.
  * Filtres en temps réel (Tous, Secouristes, En attente, En cours).
  * Bouton de recentrage GPS sur la position actuelle.
  * Mise à jour fluide sans rechargement de page via injection JS et auto-rafraîchissement périodique (12s).
  * Clic sur un marqueur d'incident ouvrant la fiche de détail interactive.

---

## 6. Endpoints Enregistrés dans `mobile/src/core/constants/endpoints.ts`

```typescript
locations: {
  update: '/api/v1/locations',
  me: '/api/v1/locations/me',
  nearbyResponders: '/api/v1/locations/responders/nearby',
  availability: '/api/v1/responders/availability',
},
incidents: {
  create: '/api/v1/incidents',
  my: '/api/v1/incidents/my',
  nearby: '/api/v1/incidents/nearby',
  byId: (id: string) => `/api/v1/incidents/${id}`,
  responders: (id: string) => `/api/v1/incidents/${id}/responders`,
  accept: (id: string) => `/api/v1/incidents/${id}/accept`,
  decline: (id: string) => `/api/v1/incidents/${id}/decline`,
  responderStatus: (id: string) => `/api/v1/incidents/${id}/responders/status`,
  resolve: (id: string) => `/api/v1/incidents/${id}/resolve`,
  cancel: (id: string) => `/api/v1/incidents/${id}/cancel`,
}
```
