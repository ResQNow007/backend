# ResQNow — Audit backend V2

**Date :** 3 décembre 2026  
**Périmètre :** `auth-service`, `incident-service`, `geolocation-service`, `notification-service`, PostgreSQL/PostGIS, Kafka, Redis, Kong, Prometheus, configuration Docker et intégrations mobiles liées aux fonctionnalités auditées.  
**Méthode :** lecture des contrôleurs, services, repositories, migrations, configurations, clients mobiles et tests présents. Les commandes `mvnw.cmd test` des trois services Spring ont réussi. Les tests Go de `notification-service`, l’infrastructure Docker et les requêtes PostgreSQL/PostGIS n’ont pas été exécutés dans le cadre de cet audit.

## 1. Synthèse

Le backend a sensiblement évolué depuis l’audit V1 : Kafka est intégré, les incidents sont maintenant spatialisés dans PostGIS, et le schéma comprend des zones polygonales, des missions de type `LineString`, des requêtes spatiales, une table outbox et un topic DLT pour les positions GPS.

**Le projet n’est toutefois pas prêt pour une exposition en production.** Les principales raisons sont :

1. **Élévation de privilèges possible dans l’API RBAC** : les routes de gestion des rôles et permissions ne sont pas réservées aux administrateurs. Un utilisateur authentifié peut s’attribuer un rôle existant, y compris `ADMIN`.
2. **Contrôle d’accès incomplet sur des données privées** : lecture de profils privés par identifiant et accès au périmètre d’un incident sans vérification de propriété/participation.
3. **Requête géospatiale « incidents proches » mal typée** : `ST_DWithin` reçoit une géométrie et une géographie; la requête est susceptible d’échouer à l’exécution. Son tri KNN ne mesure en outre pas les distances en mètres.
4. **Configuration de développement dangereuse si réutilisée en production** : secrets/identifiants par défaut, clé privée JWT fournie avec le code, interfaces d’administration et ports exposés.
5. **Dispatch, suivi et notification pas encore raccordés de bout en bout** : l’application interroge la carte toutes les 12 secondes; les positions secouristes sont envoyées par HTTP environ toutes les 15 secondes; les missions ne sont pas alimentées par ces positions. Un service de push existe, mais son topic et son schéma d’événement ne correspondent pas aux événements actuels de `incident-service`.

### État comparé à l’audit V1

| Sujet de V1 | État vérifié dans le code actuel |
|---|---|
| Kafka absent | **Corrigé en partie** : broker KRaft dans Compose; producteurs GPS/incidents, consommateur GPS, topics et DLT déclarés. Le déploiement reste mono-broker et sans réplication. |
| Incidents stockés uniquement en latitude/longitude | **Corrigé en partie** : migration PostGIS ajoute `GEOMETRY(Point,4326)` et GiST. Les colonnes latitude/longitude sont maintenues en parallèle. |
| Pas de polygones ni de lignes | **Modèle ajouté** : `rescue_zones` et `responder_missions` existent; certaines requêtes sont présentes, mais il n’y a pas de contrôleurs/API de gestion ni de parcours frontend correspondant. |
| Pas de requête topologique ni de buffer | **Ajoutés** : recherche dans une zone par `ST_Within`, repositories avec `ST_Contains` / `ST_Intersects`, endpoint de buffer. L’accès et le typage de certaines requêtes restent à corriger. |
| Pas de KNN ni de GeoHash | **Ajoutés** dans les repositories et migrations. La requête KNN des incidents est incohérente de type; le `CLUSTER` de la migration est une opération ponctuelle, pas un mécanisme d’entretien continu. |
| Pas de preuve de performance | Script `backend/infra/postgres/scripts/explain_analyze_benchmark.sql` présent; aucun résultat mesuré n’a été vérifié ici. |
| QGIS / GeoUML | Toujours à documenter/démontrer dans les livrables de projet; ce n’est pas une fonctionnalité applicative vérifiée. |

## 2. Constats détaillés

### A. Critique — Contrôle d’accès RBAC insuffisant et auto-attribution du rôle ADMIN

`RoleController` et `PermissionController` ne portent pas de restriction `@PreAuthorize`. Les routes sont donc accessibles à tout utilisateur authentifié via les règles globales des services. `RoleController` expose notamment l’association d’un rôle à n’importe quel utilisateur (`POST /api/v1/roles/{roleId}/users/{userId}`); l’annuaire de rôles est lui aussi accessible aux utilisateurs authentifiés. `RoleService.assignRoleToUser` ne vérifie pas le rôle de l’appelant.

Un utilisateur peut donc s’attribuer un rôle `ADMIN`, puis appeler les routes admin. Les opérations de création, modification et suppression des rôles/permissions ainsi que leur association sont également insuffisamment protégées. C’est le risque le plus urgent de l’audit.

**Actions immédiates**

- Réserver toute administration RBAC à `ADMIN` (ou à des autorités dédiées contrôlées côté serveur).
- Éviter qu’un utilisateur puisse modifier ses propres rôles; prévoir une opération d’administration contrôlée pour promouvoir un secouriste.
- Ajouter des tests d’intégration qui prouvent qu’un utilisateur `USER` reçoit `403` sur toutes ces routes et ne peut pas modifier son propre rôle.
- Révoquer les sessions ou invalider les jetons d’un compte dont les droits viennent d’être modifiés, ou documenter la fenêtre de validité des rôles présents dans les JWT.

**Fichiers :** `services/auth-service/src/main/java/com/resqnow/auth/controller/RoleController.java`, `PermissionController.java`, `service/RoleService.java`, `config/SecurityConfig.java`.

### B. Élevé — Contrôle d’accès objet insuffisant sur les profils et périmètres d’incident

- `GET /api/v1/users/{userId}` retourne un `UserPrivateDto` (coordonnées de profil, état du compte et rôles) sans vérifier que l’appelant est le propriétaire ou un administrateur.
- `GET /api/v1/incidents/{incidentId}/security-perimeter` vérifie l’existence de l’incident, mais ne réutilise pas la vérification d’accès de `getIncident`. Un utilisateur connecté peut demander le périmètre de n’importe quel incident connu.

Restreindre le profil à son propriétaire et aux acteurs autorisés; appliquer sur le périmètre les mêmes règles que sur les détails de l’incident. Si une visibilité publique est voulue, définir explicitement les champs et les statuts accessibles.

**Fichiers :** `services/auth-service/src/main/java/com/resqnow/auth/controller/UserController.java`, `services/incident-service/src/main/java/com/resqnow/incident/controller/IncidentController.java`, `service/IncidentService.java`.

### C. Élevé — Requête PostGIS des incidents proches incompatible en types

`IncidentRepository.findActiveIncidentsNearby` appelle `ST_DWithin(i.location, point::geography, radiusMeters)` alors que `i.location` est déclaré `GEOMETRY(Point,4326)`. PostGIS attend deux géométries ou deux géographies pour cette fonction, pas un argument de chaque type. L’endpoint `GET /api/v1/incidents/nearby` risque donc une erreur SQL à l’exécution.

Le tri utilise ensuite `i.location <-> point` en `geometry` EPSG:4326 : la distance KNN est alors exprimée selon la métrique géométrique du SRID (degrés), et non en mètres. L’index fonctionnel GiST sur `location::geography` ajouté par V3 ne correspond pas à ces expressions.

**Actions**

- Utiliser un couple homogène `i.location::geography` / `ST_SetSRID(ST_MakePoint(...),4326)::geography` pour le filtre et le tri métrique.
- Vérifier le plan d’exécution (`EXPLAIN ANALYZE`) et que le prédicat exploite l’index géographique attendu.
- Ajouter un test d’intégration PostgreSQL/PostGIS pour l’endpoint; les tests unitaires actuels ne suffisent pas à détecter cette incompatibilité.

**Fichiers :** `services/incident-service/src/main/java/com/resqnow/incident/repository/IncidentRepository.java`, `src/main/resources/db/migration/V2__spatial_incident.sql`, `V3__outbox_and_geography_index.sql`.

### D. Élevé — Outbox Kafka marquée publiée avant confirmation d’envoi

`OutboxRelay.publishPendingEvents` appelle `KafkaTemplate.send(...)`, puis marque l’événement `published=true` dans la même boucle sans attendre ni vérifier le résultat asynchrone du `Future` renvoyé. Si la publication échoue après l’appel, l’événement peut être considéré comme publié et ne pas être réessayé. Des exécutions concurrentes du relay sur plusieurs instances peuvent aussi sélectionner les mêmes événements sans mécanisme de réservation/claim.

**Actions**

- Marquer l’événement publié uniquement après confirmation du broker, et traiter explicitement les échecs.
- Concevoir le relay pour un traitement concurrent sûr (claim/lock, ou autre mécanisme transactionnel adapté), puis rendre les consommateurs idempotents, car l’outbox fournit normalement une livraison au moins une fois.
- Tester arrêt du broker, redémarrage du service, reprise après publication et doublons.

**Fichier :** `services/incident-service/src/main/java/com/resqnow/incident/kafka/OutboxRelay.java`.

### E. Note de périmètre — OTP non utilisé pour le moment

L’équipe n’utilise pas actuellement les OTP et ne demande pas leur mise en œuvre. Le code contient un service OTP et des routes associées, mais l’adaptateur email est un stub. **C’est une fonctionnalité volontairement hors périmètre pour la phase actuelle, pas une anomalie bloquante ni une action à prioriser.** Aucun travail d’intégration email ou d’interface OTP n’est requis avant que cette fonctionnalité soit demandée.

Si l’OTP est activé ultérieurement, il faudra alors prévoir une livraison réelle et le rattacher à un parcours métier. En attendant, le frontend ne doit pas présenter cette capacité comme disponible.

### F. Élevé — Clés et valeurs de développement à remplacer avant production

- Une clé privée RSA par défaut est présente sous les ressources de `auth-service`; la clé publique est également embarquée dans les services consommateurs.
- Compose et l’application proposent des valeurs de repli pour le mot de passe PostgreSQL, le compte administrateur initial et le mot de passe par défaut de cet administrateur.
- Redis et Kafka sont configurés sans authentification/TLS dans le Compose observé; plusieurs ports de services sont publiés sur l’hôte.

Considérer la clé privée présente dans le dépôt comme non fiable pour un environnement réel : la remplacer/faire tourner, l’injecter depuis un gestionnaire de secrets et ne pas la construire dans l’image. Retirer les mots de passe de repli en production et refuser le démarrage si les secrets requis sont absents. Utiliser des identités distinctes pour les services, TLS et des réseaux/ports privés.

**Fichiers :** `services/auth-service/src/main/resources/keys/`, clés publiques sous les services, `infra/compose.yaml`, `services/auth-service/src/main/resources/application.properties`.

### G. Élevé — API de gestion trop exposée dans Compose et Kong

- Le service Kong Admin API écoute sur `0.0.0.0:8001`, est publié par Compose et n’est pas protégé par une authentification visible dans la configuration. Restreindre cette interface au réseau d’administration/local.
- PostgreSQL, Redis, Kafka et les trois services Spring exposent également des ports hôte; les accès directs contournent les protections et limitations de Kong. En production, ne publier que le proxy nécessaire.
- Kong CORS annonce `origins: ["*"]` et `credentials: true`; cette combinaison ne constitue pas une politique d’origine restrictive et doit être remplacée par une liste explicite.
- Le rate limiting observé est en mémoire (`policy: local`) et ses limites ne sont pas partagées entre plusieurs nœuds Kong. La connexion et l’inscription n’ont pas de règle différenciée visible.

**Fichier :** `infra/kong/kong.yml`, `infra/compose.yaml`.

### H. Moyen/élevé — Politiques CORS incohérentes entre gateway et services

Kong autorise `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS`. Les `SecurityConfig` d’`incident-service` et `geolocation-service` n’autorisent que `GET`, `POST`, `PATCH`, `OPTIONS`; un navigateur appelant directement ces services ne peut donc pas prévoler les routes `PUT`/`DELETE`. Le trafic normalement routé via Kong dépend de la politique du plugin global, configurée avec `origins: ["*"]` et `credentials: true`, qui n’est pas une allowlist d’origines restrictive. Les origines Spring ont par défaut `http://localhost:5173`, à distinguer des origines de déploiement.

Aligner les couches, configurer des origines explicites selon l’environnement et valider les requêtes OPTIONS réellement émises depuis l’origine frontend, en passant par Kong.

**Fichiers :** `services/incident-service/src/main/java/com/resqnow/incident/config/SecurityConfig.java`, `services/geolocation-service/src/main/java/com/resqnow/geolocation/config/SecurityConfig.java`, `infra/kong/kong.yml`.

### I. Note de contexte — Mise à jour du schéma en développement

Le projet étant actuellement en développement et non en production, l’équipe souhaite utiliser `spring.jpa.hibernate.ddl-auto=update` pour mettre à jour le schéma. **Flyway n’est pas une exigence de la phase actuelle.**

Il existe toutefois un écart de configuration à corriger pour respecter ce choix : `incident-service` et `geolocation-service` activent encore Flyway et possèdent des scripts qui peuvent être exécutés au démarrage, alors qu’il est désactivé dans `auth-service`. Pour le workflow demandé maintenant, désactiver Flyway dans les deux services spatiaux et conserver `ddl-auto=update`; ne pas introduire de nouvelles migrations dans les travaux d’implémentation actuels.

Le choix de `update` reste à réévaluer avant une mise en production. Les tests auth utilisent H2 et ne valident pas les fonctions PostGIS.

**Fichiers :** `application.properties` des trois services Spring et scripts actuellement présents dans `incident-service` / `geolocation-service`.

### J. Moyen — Fonctionnalités spatiales déclarées sans parcours applicatif complet

- `rescue_zones` et `responder_missions` existent en base; des repositories proposent des opérations spatiales, mais aucune route HTTP ne permet de créer/administrer les zones ou d’enregistrer les missions/tracés.
- `ResponderMissionRepository.simplifyRoute` passe une tolérance à `ST_Simplify` sur une `LineString` EPSG:4326. Cette tolérance est une unité angulaire, pas une distance en mètres; choisir et documenter une projection métrique ou une tolérance géographique appropriée.
- Les colonnes `latitude`/`longitude` et `location` dans `incidents` représentent les mêmes coordonnées; leur maintien peut produire des données divergentes si une écriture n’actualise qu’une représentation.
- Le `CLUSTER` de V2 réorganise la table à cet instant; il ne maintient pas automatiquement le regroupement après les écritures ultérieures.

Ces fonctions ne doivent être présentées comme fonctionnalités disponibles du produit que lorsqu’elles ont un contrat API, des règles d’accès et des tests.

### K. Moyen — Volume des réponses et contrats API incomplets

Les listes d’incidents et d’utilisateurs ne sont pas paginées; les recherches dans des zones/incidents et les listes de sessions peuvent croître sans borne côté API. Ajouter pagination, filtres documentés et limites maximales. Aucun contrat OpenAPI n’a été trouvé dans le périmètre inspecté. `GET /{incidentId}/security-perimeter` renvoie un texte GeoJSON (`String`) plutôt qu’un objet GeoJSON typé, ce qui impose un parsing spécial côté client.

### L. Élevé — Dispatch de proximité, suivi des missions et notifications non intégrés

#### État réellement présent

- `mobile/src/features/map/presentation/screens/MapScreen.tsx` appelle `loadMapData` au montage, puis toutes les **12 secondes**. Les erreurs des appels de carte sont interceptées sans notification à l’utilisateur et réinitialisent la liste correspondante à vide.
- Cette carte charge les secouristes **disponibles** à proximité et les incidents actifs; elle ne relie pas un secouriste accepté à une mission donnée. Si une réponse de secouriste ne fournit pas de coordonnées, le code mobile fabrique actuellement des points décalés autour du centre. Ces points synthétiques ne sont pas des positions et doivent être supprimés.
- `HomeScreen` démarre le suivi GPS foreground d’un secouriste disponible avec un intervalle demandé de **15 secondes**; `LocationService` demande aussi un déplacement minimal de **10 mètres**. Chaque relevé appelle `POST /api/v1/locations` en HTTP. Ce n’est pas actuellement une diffusion GPS temps réel : `POST /api/v1/locations/stream` existe, mais le mobile observé ne l’utilise pas.
- `geolocation-service` publie `GpsLocationEvent(userId, latitude, longitude, accuracy, timestamp)` dans `gps-locations`; son consommateur ne met à jour que la dernière position par utilisateur. L’événement n’identifie aucun `incidentId`/`missionId` et n’ajoute pas de points à `responder_missions.route_raw`.
- `responder_missions` possède des colonnes `LineString` et un repository qui peut calculer `ST_Length(route_raw::geography)`, mais le parcours d’acceptation ne crée pas de mission ni de route, aucun contrôleur ne fournit une route/position de mission, et aucun canal temps réel ne diffuse les mises à jour GPS aux cartes.
- Le dépôt comporte déjà `notification-service`, des routes device/preferences/history et un client Expo pour enregistrer le token push. L’application tente d’enregistrer l’appareil après authentification et dispose d’une UI de préférences. Ce n’est donc pas l’absence de tout système push qui bloque le cas métier.
- En revanche, la configuration observée de notification-service consomme `notifications.events`, alors que `incident-service` publie sur `incident-events`. La configuration locale `.env` confirme ces noms distincts. De plus, le message incident sérialisé par le producer (`type`, `incident`) n’a pas le schéma `EventEnvelope` exigé par le consommateur notification (`event_id`, `event_type`, `producer`, `target`, `data`). Le service incident ne publie par ailleurs que des événements de création et de résolution via le producteur/outbox observé; aucun dispatch de proximité n’émet de notification ciblée aux secouristes.

#### Travaux backend nécessaires

1. **Événement incident canonique** : à la création, persister l’incident et son événement dans la même transaction outbox. Définir/versionner un contrat stable (identifiant d’événement, type, producteur, date, `incidentId`, position, description non sensible) et faire consommer ce contrat par le service de dispatch. Ne pas publier des événements de notification non idempotents depuis le chemin transactionnel.
2. **Dispatch géospatial** : faire consommer `incident.created` par le service géolocalisation/dispatch; rechercher les secouristes opt-in et disponibles dont la position est fraîche, exclure l’auteur, filtrer par rayon PostGIS et respecter leurs préférences. Réutiliser la progression configurée `1, 3, 5, 10 km` : retenir le premier rayon avec des résultats et notifier les secouristes éligibles de ce rayon; signaler explicitement si aucun secouriste n’est trouvé au rayon maximal. Le dispatch doit être idempotent par incident et limiter les doublons/réessais.
3. **Contrat avec notification-service** : publier un `EventEnvelope` accepté sur le topic configuré pour `notification-service` (actuellement `notifications.events`) avec `event_type` documenté, `target.type=RESPONDER`, `target.responder_ids` contenant les IDs trouvés, `data.incident_id` et les seuls éléments utiles à l’alerte. Aligner topic, schéma et version des producteurs/consommateurs; ne pas utiliser l’endpoint de test comme production. Respecter les préférences `dispatch_alerts`, l’idempotence `(event_id,user_id)` et le comportement de reprise/DLQ.
4. **Prise en charge concurrente** : lors de l’acceptation, créer la participation et la mission de façon atomique/idempotente, émettre `responder.accepted`, puis émettre les changements `responder.en_route`, `responder.arrived`, `responder.withdrawn`, ainsi que les événements d’incident résolu/annulé nécessaires. Les destinataires des notifications doivent être spécifiés par événement (créateur, participants, secouristes concernés) et ne pas inclure des utilisateurs non autorisés.
5. **Flux position de mission** : démarrer l’enregistrement de mission après acceptation (ou, au plus tard, quand le secouriste passe `EN_ROUTE`). Ajouter au flux GPS un identifiant de mission/incident attesté par le serveur; dériver l’identité secouriste du JWT, vérifier sa participation active, les bornes lat/lon, la fraîcheur/ordre des horodatages et l’association au bon incident. Ne jamais faire confiance à un `responderId` arbitraire du corps.
6. **Persistance de trace** : conserver la dernière position consultable et accumuler, de façon ordonnée et idempotente, les échantillons de la mission pour construire la `LineString` (ou une table d’échantillons indexée par mission/temps puis une ligne dérivée). Définir l’échantillonnage, rétention, précision et consentement; ne pas enregistrer des déplacements après fin/retrait de mission. Mettre à jour la géométrie par lots si nécessaire sans perdre de points concurrents.
7. **API de lecture sécurisée** : exposer un snapshot de suivi par incident avec les participations actives, position et timestamp récents, précision, GeoJSON de trace si disponible, distance directe et longueur parcourue. Vérifier que l’appelant est le créateur, le secouriste participant ou un admin. Un utilisateur ordinaire ne doit pas voir les points de tous les secouristes disponibles.
8. **Canal temps réel** : ajouter un flux WebSocket authentifié (ou une solution équivalente documentée) pour pousser les changements d’incident et les points de mission. Autoriser les abonnements uniquement aux incidents que le serveur a vérifiés pour l’utilisateur. Diffuser une position avec `missionId`, `incidentId`, coordonnées, accuracy, `recordedAt` et version/séquence; gérer la reconnexion, les doublons et les messages hors ordre. Le REST reste le snapshot initial et le mécanisme de resynchronisation.
9. **Distance sans ambiguïté** : `ST_Length(route_raw::geography)` mesure la longueur totale de la trace effectivement parcourue, pas la distance restante jusqu’à l’incident. Pour l’écart courant, calculer `ST_Distance(responder_location::geography, incident_location::geography)` en mètres et le libeller **distance directe**. Pour une distance restante par route et un ETA routier, intégrer ultérieurement un moteur de routage; ne pas les déduire de `ST_Length` d’une trace GPS.

#### Infrastructure et sécurité à traiter avec cette intégration

- Le `notification-service` est actuellement routé par Kong pour l’historique, les appareils et les préférences; les routes d’injection d’événements ne figurent pas dans les routes Kong. Les appels producteurs-consommateurs doivent rester service-à-service, non accessibles au client mobile.
- Dans la configuration locale vérifiée, `NOTIFICATION_ENABLE_TEST_ROUTES=true` et la clé interne est absente; `OptionalInternalAuth` permet les requêtes sans clé quand la valeur est vide, tandis que le port 8084 est publié. Désactiver les routes de test hors usage local, exiger une authentification interservices et isoler ce port même en environnement partagé.
- Le fichier `.env` n’a pas été copié dans ce rapport; seuls les noms de variables et les noms de topics utiles au diagnostic ont été inspectés. Les secrets FCM/JWT doivent rester hors des documents et des artefacts remis à une autre IA. Fournir les credentials au runtime par un secret/montage protégé, pas en recopiant les valeurs dans le code ou les prompts.
- Kong doit router le nouvel endpoint WebSocket avec l’upgrade requis, sans assouplir les protections HTTP existantes. Configurer les origines/headers CORS nécessaires aux endpoints REST du mobile/web.

## 3. Architecture et fonctions vérifiées

### Authentification (`auth-service`, port interne 8081)

- Inscription, connexion par email/mot de passe et connexion sociale (Google/Facebook selon les verificateurs configurés).
- JWT d’accès RSA, durée configurée à 15 minutes; refresh token opaque conservé sous forme hashée et renouvelé lors d’un refresh.
- Déconnexion par session, déconnexion de toutes les sessions, consultation/révocation des sessions.
- Publication de la clé publique sous forme JWKS.
- Un squelette OTP existe dans le code, mais cette fonction n’est pas utilisée ni requise pour le moment.
- Gestion de comptes, rôles, permissions et statistiques administrateur; la protection RBAC de plusieurs contrôleurs doit être corrigée (voir A).

### Incidents (`incident-service`, port interne 8082)

- Création, liste personnelle, lecture, recherche active à proximité et dans une zone à risque.
- Acceptation/refus d’un incident par un secouriste; cycle de statut de participation `ACCEPTED → EN_ROUTE → ARRIVED → WITHDRAWN`.
- Résolution et annulation selon propriétaire/participant/administrateur.
- PostGIS : points, zones polygonales, lignes de mission, GiST, GeoJSON de périmètre de sécurité, relations topologiques.
- Événements Kafka via outbox (fiabilité à corriger, voir D).

### Géolocalisation (`geolocation-service`, port interne 8083)

- Enregistrement synchrone d’une dernière position et publication GPS par endpoint asynchrone Kafka.
- Stockage PostGIS `GEOGRAPHY(Point,4326)`, précision, horodatage, GiST et GeoHash.
- Recherche des secouristes disponibles dans un rayon, filtrés par fraîcheur (90 secondes par défaut), avec rayons progressifs configurés `1, 3, 5, 10 km`.
- Mise à jour de la disponibilité du secouriste.

### Notifications (`notification-service`, port interne 8084)

- Service Go avec enregistrement des appareils, préférences, historique, consommateur Kafka et provider FCM.
- Le mobile Expo enregistre un push token natif après authentification, gère les notifications reçues/les clics et expose les préférences.
- Le service et le socle mobile existent, mais le dispatch incident → recherche des secouristes → événement canonique → notification push n’est pas raccordé; voir L.

### Infrastructure

- Docker Compose : PostgreSQL/PostGIS 16, Kafka 3.7 en KRaft mono-nœud, Redis 7, quatre services applicatifs (trois services Spring et `notification-service` Go), Kong DB-less et Prometheus.
- Bases distinctes `resqnow_auth`, `resqnow_incident`, `resqnow_geolocation`, mais instance PostgreSQL et identifiants configurés partagés.
- Kong route les préfixes API vers les services et ajoute CORS, limitation de débit, limite de taille, correlation ID et logs.

## 4. Priorités de correction

| Priorité | Action |
|---|---|
| **P0 — avant toute exposition** | Corriger l’autorisation des contrôleurs rôles/permissions et empêcher l’auto-attribution de rôle; tester avec un compte non admin. |
| **P0 — avant toute exposition** | Protéger la lecture du profil par ID et le périmètre incident avec des contrôles d’accès objet. |
| **P0 — fonctionnalité** | Corriger les types dans la recherche d’incidents proches; ajouter un test d’intégration PostGIS et vérifier l’index utilisé. |
| **P0 — secrets** | Remplacer la clé privée embarquée et supprimer les mots de passe/identifiants de repli; isoler Kong Admin API et ports internes. |
| **P1** | Rendre l’outbox fiable et idempotente; tester les pannes Kafka et les redémarrages. |
| **P1** | Aligner CORS et rate limits sur les clients et l’environnement déployé. |
| **P1 — fonctionnalité** | Raccorder le dispatch incident géospatial à `notification-service` avec topic et `EventEnvelope` cohérents; protéger les routes internes/test. |
| **P1 — fonctionnalité** | Créer et alimenter les missions avec les positions GPS authentifiées; exposer un snapshot protégé et remplacer le polling carte 12 s par un canal live avec reprise REST. |
| **P1 — exactitude** | Supprimer les positions fictives de la carte; calculer séparément distance directe (`ST_Distance`) et trace parcourue (`ST_Length`). |
| **P2** | Ajouter pagination/limites et contrat OpenAPI. |
| **P2** | Ajouter les APIs de zones/missions uniquement si le produit/frontend en a besoin; clarifier unités et SRID des trajets. |

**Hors périmètre immédiat :** préparer un processus de migration de schéma de production et remplacer `ddl-auto=update`; à réexaminer lors de la préparation du déploiement.

## 5. Vérification exécutée et limites

- `services/auth-service`: `.\mvnw.cmd test -q` — réussi.
- `services/incident-service`: `..\auth-service\mvnw.cmd test -q` — réussi.
- `services/geolocation-service`: `..\auth-service\mvnw.cmd test -q` — réussi.
- Les tests visibles comprennent un test de contexte auth, cinq tests incident et trois tests geolocation. Ils ne constituent pas une validation complète des contrôles d’accès, des migrations ni des requêtes contre PostGIS/Kafka réels.
- Pas de démarrage de Compose, test d’API bout en bout, profil de production, test de charge ou mesure `EXPLAIN ANALYZE` exécuté pour cet audit.

