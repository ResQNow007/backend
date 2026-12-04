# ResQNow — Spécification fonctionnelle frontend

**Date :** 3 décembre 2026  
**Cible observée :** application mobile Expo/React Native existante dans `mobile/`. Cette spécification décrit les parcours frontend à livrer et leur contrat avec le backend présent. Les interfaces Web éventuelles peuvent reprendre les mêmes modules/API.

## 1. Objectif et rôles

Le frontend permet à trois profils de travailler dans une application de secours :

| Rôle | Parcours principal |
|---|---|
| `USER` | Créer une alerte SOS/incident, voir ses signalements et suivre les secouristes affectés à ses incidents (pas les positions de tous les secouristes proches). |
| `RESPONDER` | Se rendre disponible, transmettre sa position, trouver des incidents proches, accepter/refuser une intervention et mettre à jour son avancement. |
| `ADMIN` | Consulter les statistiques et utilisateurs, attribuer les rôles, suspendre, bannir et réactiver les comptes. |

Le rôle pilote l’expérience et l’affichage, mais **ne remplace jamais l’autorisation backend**. Certaines routes de gestion RBAC ne sont actuellement pas correctement protégées : ne pas les utiliser en production avant les corrections P0 de `backend/AUDIT_V2.md`.

## 2. État de départ constaté

Le dépôt mobile contient déjà une base Expo avec Redux Toolkit, React Navigation, Axios, Expo Location et SecureStore. Les composants et appels existants couvrent partiellement :

- connexion email/mot de passe et inscription;
- refresh de session;
- accueil SOS, création d’incident et état de disponibilité secouriste;
- liste/détail d’incidents et actions secouriste;
- carte Mapbox avec incidents/secouristes;
- enregistrement du token push natif, écoute des notifications et préférences;
- profil en lecture seule et déconnexion;
- aperçu admin et gestion d’utilisateurs.

L’authentification prévue pour le frontend actuel est exclusivement par email et mot de passe. Aucun parcours social ou OTP n’est à implémenter. La carte interroge actuellement les données toutes les 12 secondes; ce polling ne suit pas le déplacement d’un secouriste avec une précision suffisante. Le GPS du secouriste est envoyé par HTTP environ toutes les 15 secondes avec un seuil de déplacement de 10 m. Le push et ses réglages sont déjà partiellement présents, mais le dispatch incident → secouristes proches → push n’est pas raccordé. Les autres points à compléter ou vérifier sont l’historique/révocation des sessions, la gestion d’erreurs hors ligne, les tests fonctionnels et la sécurisation du bootstrap. La carte nécessite un jeton Mapbox public configuré par environnement. Le profil n’a pas d’API de modification.

### Modules existants à réutiliser

- `mobile/src/core/services/ApiCLient.ts` : client Axios, ajout du Bearer, renouvellement mutualisé lors d’un 401.
- `mobile/src/core/services/TokenStorageService.ts` : stockage local des jetons.
- `mobile/src/features/authentification/` : authentification et bootstrap.
- `mobile/src/features/incidents/` : API, modèles, hooks, liste et modales.
- `mobile/src/features/geolocation/` : GPS, disponibilité et recherche de secouristes.
- `mobile/src/features/map/` : écran Mapbox.
- `mobile/src/features/notifications/` : enregistrement token, préférences et listeners push.
- `mobile/src/features/admin/` : statistiques et gestion utilisateur.

Conserver l’organisation feature-first, typer les DTOs et mutualiser les états loading/error/empty au lieu de dupliquer la logique dans les écrans.

## 3. Configuration API et règles communes

- Base URL pilotée par `EXPO_PUBLIC_API_URL`; le fallback actuel est une URL publique codée dans le client. Fournir des configurations explicites dev/test/prod et éviter tout secret dans les variables `EXPO_PUBLIC_*`.
- Préfixes servis par Kong : `/api/v1/auth`, `/api/v1/users`, `/api/v1/sessions`, `/api/v1/admin`, `/api/v1/roles`, `/api/v1/permissions`, `/api/v1/incidents`, `/api/v1/locations`, `/api/v1/responders`, `/api/v1/notifications`.
- Envoyer `Authorization: Bearer <accessToken>` pour les routes privées. Les requêtes d’inscription/login doivent aussi avoir les métadonnées appareil attendues : `X-Device-Id`, `X-Device-Name`, `X-Platform`. En login, ces valeurs sont également des propriétés requises du JSON.
- Les coordonnées sont transmises comme nombres décimaux : `latitude` entre -90 et 90, `longitude` entre -180 et 180. Mapbox attend `[longitude, latitude]` pour son API de carte.
- Traiter explicitement `401` (refresh une fois), `403` (permissions), `409` (conflit), erreurs de validation, timeout et indisponibilité réseau. Afficher un retour visible et actionnable, sans créer un faux état de succès.
- Certains endpoints retournent `204 No Content`; ne pas tenter de parser un corps JSON. `POST /api/v1/locations/stream` retourne `202 Accepted`, ce qui signifie que la position est mise en file, pas nécessairement persistée.
- Pour le futur canal temps réel, REST sert à charger un snapshot et resynchroniser; WebSocket sert aux changements fréquents. Les deux doivent appliquer le même contrôle d’accès incident.
- Prévoir boutons désactivés pendant l’envoi, prévention de double-tap et rafraîchissement après mutation. Il n’existe pas d’idempotency key pour SOS.

## 4. Parcours fonctionnels et contrat HTTP

Toutes les URLs ci-dessous sont relatives à `EXPO_PUBLIC_API_URL`.

### 4.1 Bienvenue, compte et session

#### Écrans

1. Splash/bootstrap (lecture du stockage et restauration de session).
2. Bienvenue, connexion, inscription.
3. Gestion des sessions et déconnexion.

#### Endpoints

| Méthode et route | Corps / résultat attendu |
|---|---|
| `POST /api/v1/auth/register` | JSON `{ fullName, email, phoneNumber, password }`; `fullName` ≤150, téléphone ≤30, mot de passe 8–100. Retour `201` avec `{ tokens, user }`. |
| `POST /api/v1/auth/login` | JSON `{ email, password, deviceId, deviceName, platform }`; `deviceId` et `platform` obligatoires. Retour `{ tokens, user }`. |
| `POST /api/v1/auth/refresh` | JSON `{ refreshToken }`; remplace et stocke les deux jetons. |
| `POST /api/v1/auth/logout` | JSON `{ refreshToken }`; retour `204`. Effacer localement même si l’API est momentanément indisponible. |
| `POST /api/v1/auth/logout-all` | Bearer requis, aucun corps; retour `204`. |
| `GET /api/v1/users/me` | Renvoie le profil privé de la session courante. |
| `GET /api/v1/sessions` / `GET /api/v1/sessions/active` | Liste des sessions du compte courant. |
| `DELETE /api/v1/sessions/{sessionId}` | Révoque une autre session du même compte; retour `204`. |
| `GET /api/v1/auth/.well-known/jwks.json` | Clé publique JWKS, normalement consommée par les services et non par l’écran mobile. |

Le profil retourné contient notamment `id`, `fullName`, `email`, `phoneNumber`, `accountStatus`, `authProvider`, `roles`, `permissions`, `createdAt`, `updatedAt`. Les jetons contiennent `accessToken`, `refreshToken`, `tokenType` et leurs dates d’expiration.

**Comportement important :** si la restauration de session échoue pour une raison réseau, afficher un écran d’indisponibilité/offline et conserver un état d’identité vérifié auparavant si la politique produit le permet. Le bootstrap actuel fabrique un profil générique après échec réseau de `/users/me`; ne pas reprendre cette stratégie, car elle fait croire que l’utilisateur est authentifié avec un profil incomplet.

### 4.2 Accueil et SOS (`USER`)

1. Demander l’autorisation de localisation au moment où elle devient utile; expliquer pourquoi elle est nécessaire.
2. Afficher distinctement permission refusée, GPS en recherche, position connue, précision, dernière mise à jour et panne réseau.
3. Permettre l’envoi SOS rapide avec confirmation et une option de description.
4. Envoyer la position réellement observée; si elle n’est pas connue, proposer une correction manuelle/une nouvelle tentative plutôt que transmettre une coordonnée nulle.
5. Après création, montrer l’identifiant court, le statut `SEARCHING` et l’accès au détail.

**Création incident :** `POST /api/v1/incidents` avec `{ description?: string, latitude, longitude }`; description ≤2 000 caractères. Retour `201` avec `id`, `userId`, description, coordonnées, statut, date de création et date de résolution éventuelle.

Un SOS est une action à fort impact : confirmation adaptée, anti-double-envoi, retour d’échec explicite, et ne jamais laisser entendre que les secours ont été alertés si la requête a échoué.

### 4.3 Incidents : liste, détail et suivi

#### Endpoints

| Méthode et route | Rôle / usage |
|---|---|
| `POST /api/v1/incidents` | Utilisateur authentifié : créer un incident. |
| `GET /api/v1/incidents/my` | Liste des incidents créés par l’utilisateur; pas de pagination actuellement. |
| `GET /api/v1/incidents/{incidentId}` | Détail si propriétaire, participant ou administrateur. |
| `GET /api/v1/incidents/{incidentId}/responders` | Secouristes associés, selon les mêmes droits que le détail. |
| `PATCH /api/v1/incidents/{incidentId}/cancel` | Propriétaire ou admin; confirmation UI requise. |
| `PATCH /api/v1/incidents/{incidentId}/resolve` | Propriétaire, participant ou admin. |
| `GET /api/v1/incidents/nearby?latitude=&longitude=&radiusKm=` | `RESPONDER`/`ADMIN`; incidents actifs, rayon par défaut 10 km, maximum 100 km. **Endpoint à corriger côté backend avant utilisation** (problème géométrie/géographie décrit dans l’audit V2). |
| `GET /api/v1/incidents/in-zone?riskLevel=CRITICAL` | `RESPONDER`/`ADMIN`; filtre de risque. Aucun écran de gestion des niveaux/zones n’est exposé. |
| `GET /api/v1/incidents/{incidentId}/security-perimeter?bufferMeters=500` | Buffer de 10 à 10 000 m; renvoie actuellement du texte GeoJSON et son contrôle d’accès est insuffisant. Ne pas l’exposer à des utilisateurs non autorisés avant correction. |

Valeurs de statut incident : `SEARCHING`, `IN_PROGRESS`, `RESOLVED`, `CANCELLED`. Prévoir un libellé et une couleur accessibles pour chacun, un état vide, le pull-to-refresh et le détail avec coordonnées/horodatage.

Le backend n’offre pas encore de flux WebSocket/SSE pour les mises à jour ou positions. Le service push existe, mais il n’est pas raccordé au dispatch de proximité (voir 4.5). À l’instant, `MapScreen` recharge incidents et secouristes toutes les 12 secondes. Le polling peut rester un fallback temporaire en foreground, avec arrêt en arrière-plan, prévention des requêtes qui se chevauchent, backoff et indication de fraîcheur; il ne constitue pas le flux live cible.

### 4.4 Mode secouriste

#### Disponibilité et position

- Afficher l’action disponibilité uniquement si le rôle `RESPONDER` est confirmé.
- `PATCH /api/v1/responders/availability` avec `{ available: boolean }`; le serveur renvoie `responderId`, `available`, `updatedAt`.
- Commencer à envoyer des coordonnées uniquement avec consentement/visibilité claire. L’écran existant transmet une position foreground périodique lorsqu’un secouriste est disponible; spécifier et tester le comportement en arrière-plan sur iOS/Android avant de le promettre.
- `POST /api/v1/locations` avec `{ latitude, longitude, accuracy }` persiste la dernière position puis publie un événement GPS.
- `POST /api/v1/locations/stream` accepte la position asynchroniquement (`202`) et la consomme par Kafka. Utiliser cette route uniquement si le client sait traiter le fait que la sauvegarde peut être différée.
- `GET /api/v1/locations/me` renvoie la dernière position connue.

#### Dispatch

- `GET /api/v1/incidents/nearby?latitude=&longitude=&radiusKm=10` : incidents urgents à proximité, après correction de la requête SQL.
- `POST /api/v1/incidents/{id}/accept` : accepte l’incident; première acceptation fait passer l’incident à `IN_PROGRESS`. Retour de la participation.
- `POST /api/v1/incidents/{id}/decline` : refuse l’incident, retour `204`.
- `PATCH /api/v1/incidents/{id}/responders/status` avec `{ status }`: états permises par le serveur : `EN_ROUTE`, `ARRIVED`, `WITHDRAWN` (la transition doit être valide depuis l’état courant). Afficher une confirmation pour le retrait.
- `GET /api/v1/incidents/{id}/responders` : liste des participations visibles à l’utilisateur autorisé.

L’ordre des transitions est `ACCEPTED → EN_ROUTE → ARRIVED → WITHDRAWN`; `ACCEPTED` est créé par l’action d’acceptation, et `WITHDRAWN` termine la participation. Rafraîchir le détail après mutation et rendre les transitions invalides impossibles depuis l’interface, sans compter sur cette validation UI pour la sécurité.

#### Secouristes proches et carte

- `GET /api/v1/locations/responders/nearby?latitude=&longitude=&radiusKm=1&progressive=false`.
- `progressive=true` demande au backend les rayons configurés successivement (1, 3, 5, 10 km) et s’arrête au premier résultat. Réponse : `{ radiusKm, responders: [{ responderId, distanceMeters, latitude?, longitude? }] }`.
- `GET /api/v1/locations/tile/{tilePrefix}` est réservé `RESPONDER`/`ADMIN`; vérifier avec le backend si cette route est réellement requise pour le rendu de carte.
- Présenter les distances en unités lisibles et différencier position courante, incident `SEARCHING`, intervention `IN_PROGRESS` et secouriste disponible.
- Le mobile actuel utilise Mapbox GL JS via WebView et attend `EXPO_PUBLIC_MAPBOX_TOKEN` (token public restreint aux usages nécessaires). Prévoir attribution cartographique et états sans token, chargement, erreur et permission GPS refusée.

#### Comportement cartographique à implémenter

1. Charger un snapshot REST des incidents autorisés, des secouristes disponibles qui peuvent être affichés à ce rôle, des participants affectés aux incidents et de leurs positions récentes. Ensuite, consommer le flux live décrit ci-dessous; ne pas relancer tous les appels REST de carte toutes les 12 secondes en fonctionnement normal.
2. `RESPONDER`/`ADMIN` peuvent voir les incidents actifs de leur périmètre et les secouristes disponibles selon les règles de dispatch. Par défaut, `USER` voit ses incidents et uniquement les secouristes affectés à ses incidents, pas les positions de tous les secouristes disponibles. Toujours appliquer le contrôle d’accès serveur.
3. Après acceptation, montrer un marqueur distinct pour le secouriste affecté, son statut (`ACCEPTED`, `EN_ROUTE`, `ARRIVED`), l’heure de dernière position et, si disponible, la trace réellement parcourue sous forme GeoJSON `LineString`. Sur chaque nouvelle position live, déplacer le marqueur et actualiser la trace sans recréer toute la carte.
4. Afficher l’écart courant sous le libellé **Distance directe**. Il est calculé entre la dernière position et l’incident sur `GEOGRAPHY` (mètres). `ST_Length(route_raw::geography)` représente la longueur du trajet GPS déjà parcouru; si utile, l’afficher séparément comme **Parcours effectué**. Ce n’est ni la distance restante ni un itinéraire routier. Ne pas afficher d’ETA sans service de routage.
5. Si les coordonnées manquent ou sont périmées, ne pas inventer de coordonnées, ne pas placer de marqueur au centre de la carte et ne pas déplacer un secouriste à partir d’une interpolation présentée comme une position réelle. Montrer « Position indisponible » ou « Position datant de … ».
6. Dans `MapScreen.tsx`, supprimer le fallback qui construit des latitudes/longitudes synthétiques pour les secouristes sans coordonnées. Les échecs REST/socket doivent conserver le dernier état valide avec un indicateur périmé et action « Réessayer », plutôt que vider silencieusement les marqueurs.

#### API de suivi proposée — à créer côté backend

Ces routes ne sont pas encore implémentées; ce sont des contrats recommandés, à faire correspondre à la conception backend et à déclarer dans Kong :

| Méthode et route proposée | Contrat |
|---|---|
| `GET /api/v1/incidents/{incidentId}/tracking` | Snapshot autorisé des secouristes affectés : `incidentId`, `responders[]` contenant `responderId`, `status`, `position { latitude, longitude, accuracy, recordedAt }`, `distanceDirectMeters`, `routeGeoJson?`, `routeLengthMeters?`. Retourner les coordonnées seulement au créateur, aux participants et aux admins. |
| `WS /api/v1/realtime` (ou chemin équivalent) | Connexion authentifiée par un mécanisme qui ne place pas le JWT dans les logs/URL; abonnement à un incident autorisé; événements versionnés `incident.updated` et `responder.location.updated`. Reconnexion avec reprise par snapshot REST. Kong doit autoriser/proxyfier correctement l’upgrade WebSocket. |

Exemple de message de position live : `{ type, eventId, sequence, incidentId, missionId, responderId, position: { latitude, longitude, accuracy, recordedAt }, distanceDirectMeters, routeGeoJson?, routeLengthMeters? }`. Valider à la réception le type et l’incident, ignorer doublons/versions antérieures et ne pas faire confiance à l’identité ou aux permissions déclarées dans un message client.

Le hook de carte doit ouvrir/fermer le socket selon l’écran et l’état de l’application, reprendre après perte réseau avec délai progressif, charger le snapshot à la reconnexion, ne pas appliquer un point plus ancien que le dernier reçu et afficher l’horodatage de la donnée. Tant que ce backend n’est pas disponible, conserver le polling actuel comme fallback clairement identifié et configurable, sans le qualifier de suivi temps réel.

### 4.5 Notifications push et alertes de dispatch

#### Socle déjà présent

- Au démarrage, `App.tsx` installe `PushNotificationManager`, configure l’affichage foreground, attache les listeners de réception/clic et appelle l’enregistrement du token lorsque l’utilisateur est authentifié.
- `PushNotificationService` récupère le token natif via `expo-notifications`, l’enregistre auprès du backend, synchronise les rotations de token et désenregistre l’appareil au logout.
- La section de préférences du profil utilise les endpoints et permet d’activer/désactiver les familles d’alertes. Le backend a un historique consultable.
- L’intégration push doit être vérifiée sur de vrais appareils Android/iOS avec le provider FCM et la configuration native iOS nécessaires; un simulateur ne prouve pas la livraison.

#### Endpoints déjà présents

| Méthode et route | Utilisation frontend |
|---|---|
| `POST /api/v1/notifications/devices` | Authentifié : `{ device_id, platform, push_token, app_version?, device_name? }`; enregistrer après permission OS accordée. |
| `GET /api/v1/notifications/devices` | Lister les appareils enregistrés du compte si une UI de gestion est souhaitée. |
| `DELETE /api/v1/notifications/devices/{device_id}` | Désenregistrer cet appareil au logout ou à la demande. |
| `GET /api/v1/notifications/preferences` | Charger `{ incident_updates, dispatch_alerts, responder_updates, system_alerts }`. |
| `PUT /api/v1/notifications/preferences` | Enregistrer les préférences correspondantes. |
| `GET /api/v1/notifications/my?limit=20&offset=0` | Historique paginé côté service; ajouter un écran inbox si demandé. |

Les appels `POST /api/v1/notifications/events`, `/send-direct` et `/test/*` ne sont pas des endpoints frontend : ils sont destinés aux producteurs/services de confiance ou au test local. Ne jamais embarquer de clé interne dans l’application mobile.

#### Parcours dispatch à raccorder (backend requis)

1. Sur `POST /api/v1/incidents`, le backend enregistre l’incident et publie durablement un événement `incident.created`.
2. Le service de dispatch recherche les secouristes opt-in, disponibles et dont la dernière position est fraîche, en excluant l’auteur. Reprendre le comportement progressif déjà configuré : chercher successivement à 1, 3, 5 puis 10 km; retenir le premier rayon contenant des secouristes et notifier tous les candidats éligibles de ce rayon. Si aucun n’est trouvé au rayon maximal, l’interface de l’auteur doit pouvoir signaler qu’aucun secouriste disponible n’a été localisé, sans prétendre qu’une push a été livrée.
3. Le dispatch produit un événement `EventEnvelope` compatible avec notification-service sur son topic configuré (actuellement le nom de configuration est `KAFKA_TOPIC_NOTIFICATION_EVENTS`, dont la valeur locale ne correspond pas au topic `incident-events`). Le payload doit inclure un `event_id` stable, `event_type` documenté, `version`, `producer`, `occurred_at`, `target.type=RESPONDER`, les `responder_ids` ciblés et `data.incident_id`/les détails minimaux. Aligner le topic et le schéma avec l’implémentation réelle avant intégration.
4. Le service notifications applique `dispatch_alerts`, persiste l’événement de façon idempotente et livre le push. La notification contient `incidentId` et un identifiant/écran de destination. Au tap, ouvrir le détail de CET incident, recharger son état via REST, et appliquer l’autorisation; ne pas simplement ouvrir la carte ou une liste sans sélectionner l’incident.
5. À l’acceptation, mettre à jour l’écran de l’auteur et informer les participants concernés; ne pas envoyer de nouvelle alerte SOS à tous les secouristes pour chaque point GPS. Les positions fréquentes sont diffusées par WebSocket lorsque l’application est au premier plan, pas sous forme de push.

Gérer permission refusée, token non disponible, appareil non physique, app hors ligne, notification reçue en foreground/background/état fermé, token renouvelé et logout. Une push est une tentative de livraison dépendante du système/appareil; le succès de création d’incident ne doit pas dépendre du token push.

### 4.6 Profil et sécurité de compte

Le backend ne fournit pas de route de modification du profil, téléphone, mot de passe ou suppression de compte. Le frontend peut afficher les champs renvoyés par `/users/me` mais ne doit pas présenter de bouton « enregistrer » sans API.

Fonctions disponibles : voir les sessions, révoquer une session spécifique, se déconnecter de cette session et déconnecter toutes les sessions. Le client doit confirmer la déconnexion globale et effacer localement les jetons immédiatement.

Ne pas utiliser `GET /api/v1/users/{userId}` pour une consultation publique : cette route retourne un DTO privé et son contrôle d’accès serveur est insuffisant.

### 4.7 Administration

#### Écrans à fournir

1. Tableau de bord des comptes.
2. Liste utilisateur avec filtres par rôle/état, recherche et pagination frontend (pagination serveur à ajouter pour un volume significatif).
3. Détail compte avec rôles, statut et actions.
4. Confirmation pour suspension, bannissement, réactivation et changement de rôle.
5. États succès/erreur et rafraîchissement des statistiques après toute mutation.

#### Routes disponibles

| Méthode et route | Corps / résultat |
|---|---|
| `GET /api/v1/admin/users/stats` | `{ totalUsers, regularUsers, responders, admins }`. |
| `GET /api/v1/admin/users` | Liste de `UserAdminDto`; pas de pagination visible. |
| `PUT /api/v1/admin/users/{userId}/roles` | `{ roles: ["USER", "RESPONDER"] }`; renvoie le compte mis à jour. |
| `PATCH /api/v1/admin/users/{userId}/suspend` | `{ suspendedUntil?: ISO-8601, reason }`; `reason` obligatoire. |
| `PATCH /api/v1/admin/users/{userId}/ban` | Aucun corps. |
| `PATCH /api/v1/admin/users/{userId}/reactivate` | Aucun corps. |
| `POST /api/v1/admin/users/{userId}/roles/{roleId}` / `DELETE ...` | Attribution/retrait de rôle; à utiliser seulement après correction des protections RBAC. |

Le service auth contient également des routes de catalogue `GET/POST/PUT/DELETE /api/v1/roles` et `GET/POST/PUT/DELETE /api/v1/permissions`, ainsi que l’association d’une permission à un rôle par `/api/v1/permissions/{permissionId}/roles/{roleId}`. Ce sont des fonctions de console d’administration à ajouter uniquement si le produit l’exige, et après sécurisation backend. Les routes admin dédiées (`/api/v1/admin/users`) portent actuellement la restriction `ADMIN`; ne pas considérer l’affichage conditionnel dans la navigation comme une protection.

## 5. États transverses et confidentialité

- **Localisation** : expliquer l’usage avant permission; traiter refus, précision faible, GPS désactivé et permission retirée dans les réglages. Ne pas publier des coordonnées d’incident/secouriste dans les logs analytics.
- **Réseau** : conserver les données non sensibles déjà chargées quand c’est pertinent, afficher leur âge, proposer réessayer et ne pas transformer une erreur en profil/utilisateur fictif.
- **Jetons** : stocker dans SecureStore; éviter AsyncStorage/logs; un seul refresh simultané; si refresh refusé, vider la session et retourner à l’authentification; éviter les boucles 401.
- **Accès** : masquer les actions inadaptées au rôle, mais toujours traiter les `403`; ne jamais utiliser une route dont la confidentialité dépend seulement de l’UI.
- **Accessibilité** : labels explicites pour SOS et actions, prise en compte de Reduce Motion, contrastes et statuts compréhensibles autrement que par la couleur.
- **Langue** : interface française cohérente; les messages backend peuvent être techniques, donc traduire les erreurs usuelles sans supprimer le détail utile au diagnostic.
- **CORS** : avant une cible Web, valider le prévol depuis l’origine réelle en passant par Kong. Le gateway autorise `PUT`/`DELETE`, contrairement aux configurations CORS directes des services incident/géolocalisation; sa configuration d’origine `*` avec credentials doit aussi être remplacée/validée avec une allowlist explicite.

## 6. Éléments non fournis par le backend — ne pas simuler

Les fonctions suivantes ne sont pas des contrats disponibles ou complets dans le backend inspecté. Elles nécessitent une évolution backend avant intégration frontend :

- Dispatch de proximité et livraison push d’une alerte incident aux secouristes (le socle push existe, mais les événements ne sont pas raccordés).
- Flux WebSocket de positions/incidents, API protégée de snapshot de mission et persistance effective des traces de mission.
- SMS, email d’urgence et routage/navigation/ETA.
- Édition de profil, changement/récupération du mot de passe et suppression de compte.
- Upload de photos/vidéos, pièces jointes, commentaires ou chat.
- API d’enregistrement des missions `LineString`.
- CRUD des zones de secours/risque malgré les tables et quelques méthodes repository.
- Consultation publique des profils sécurisée, pagination serveur, recherche et filtres complets.

Ne pas inventer d’URLs ou présenter ces fonctions comme actives. Formaliser le contrat serveur et les règles de confidentialité avant leur développement.

## 7. Organisation d’implémentation suggérée

1. **API/types** : centraliser les URLs, types de réponse/erreur et DTO de chaque service; vérifier les rôles et les états enum.
2. **Auth/session** : SecureStore, refresh sans concurrence, bootstrap honnête, fermeture de session et états offline.
3. **API dispatch/notifications** : aligner le schéma de l’événement incident, topic Kafka, service géolocalisation et notification-service; tester déduplication et échec FCM.
4. **Localisation mission** : démarrer/arrêter la collecte selon disponibilité et mission; associer les points à la mission validée par backend; choisir intervalles/permissions foreground et background avant d’implémenter.
5. **Incidents/secouriste** : création SOS, recherche nearby, acceptation/refus, statut, trace persistée et accès au snapshot autorisé.
6. **Carte temps réel** : snapshot REST, WebSocket via Kong, marqueurs réels seulement, ligne GeoJSON, distance directe vs parcours effectué, reprise et fallback polling.
7. **Push frontend** : permission, registration/desregistration token, préférences, inbox si souhaité et deep-link au bon incident.
8. **Administration** : statistiques, utilisateurs, changements de rôle/statut, après validation des correctifs RBAC.
9. **Qualité** : tests API/hook, tests d’intégration Kafka/PostGIS/notifications, tests de parcours par rôle, Android/iOS réel, background/foreground, hors ligne, CORS et reconnexion.

## 8. Critères d’acceptation minimum

- Un nouvel utilisateur peut s’inscrire/se connecter et récupérer sa session après redémarrage sans identité fictive.
- Un utilisateur peut créer une alerte avec les coordonnées réellement obtenues et retrouver son statut dans « Mes incidents ».
- Le backend détecte les secouristes disponibles avec une position fraîche par rayon progressif, exclut le créateur et produit une notification de dispatch dédupliquée pour les candidats correspondants.
- Un secouriste ayant reçu une push ouvre directement le détail de l’incident concerné; l’application ne suppose pas que l’envoi FCM équivaut à une lecture ou acceptation.
- Un secouriste peut basculer sa disponibilité, accepter/refuser et faire avancer son statut; l’enregistrement GPS d’une mission active est envoyé avec contexte validé par le backend, puis arrêté à la fin/retrait.
- La carte montre les incidents autorisés et les secouristes correspondants; après acceptation, elle reçoit des positions réelles versionnées et affiche la trace parcourue. Aucun marqueur synthétique n’est permis.
- Le propriétaire d’un incident ne voit que les secouristes affectés à son incident; les autres positions ne sont jamais exposées au client USER.
- Le libellé **Distance directe** correspond à `ST_Distance` entre les deux positions en geography; **Parcours effectué** correspond à `ST_Length` de la ligne GPS. Aucune distance de route restante/ETA n’est affichée sans service de routage.
- Le canal live se reconnecte, récupère un nouveau snapshot REST, ignore les messages en double/anciens et affiche l’âge des positions. Le polling 12 secondes n’est qu’un fallback temporaire foreground.
- Les push device/preferences sont intégrés aux routes existantes; un échec d’enregistrement push ne bloque pas la création SOS.
- Un compte non admin ne voit pas les fonctions admin dans l’interface; les tests d’intégration backend prouvent aussi son interdiction d’accès.
- Un admin peut consulter les statistiques et gérer un utilisateur après validation serveur; erreurs et mutations sont toujours visibles.
- Refus GPS, absence réseau, timeout, token expiré, `403`, réponse vide `204` et réponse `202` sont traités sans état « succès » mensonger.
- Les coordonnées et jetons ne sont jamais écrits dans les logs applicatifs/analytics.

