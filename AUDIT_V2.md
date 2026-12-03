# ResQNow — Audit backend V2

**Date :** 3 décembre 2026  
**Périmètre :** `auth-service`, `incident-service`, `geolocation-service`, PostgreSQL/PostGIS, Kafka, Redis, Kong, Prometheus et configuration Docker.  
**Méthode :** lecture des contrôleurs, services, repositories, migrations, configurations, clients mobiles et tests présents. Les commandes `mvnw.cmd test` des trois services ont réussi. L’infrastructure Docker et les requêtes PostgreSQL/PostGIS n’ont pas été démarrées dans le cadre de cet audit.

## 1. Synthèse

Le backend a sensiblement évolué depuis l’audit V1 : Kafka est intégré, les incidents sont maintenant spatialisés dans PostGIS, et le schéma comprend des zones polygonales, des missions de type `LineString`, des requêtes spatiales, une table outbox et un topic DLT pour les positions GPS.

**Le projet n’est toutefois pas prêt pour une exposition en production.** Les principales raisons sont :

1. **Élévation de privilèges possible dans l’API RBAC** : les routes de gestion des rôles et permissions ne sont pas réservées aux administrateurs. Un utilisateur authentifié peut s’attribuer un rôle existant, y compris `ADMIN`.
2. **Contrôle d’accès incomplet sur des données privées** : lecture de profils privés par identifiant et accès au périmètre d’un incident sans vérification de propriété/participation.
3. **Requête géospatiale « incidents proches » mal typée** : `ST_DWithin` reçoit une géométrie et une géographie; la requête est susceptible d’échouer à l’exécution. Son tri KNN ne mesure en outre pas les distances en mètres.
4. **Configuration de développement dangereuse si réutilisée en production** : secrets/identifiants par défaut, clé privée JWT fournie avec le code, interfaces d’administration et ports exposés.
5. **Fonctions métier et de livraison incomplètes** : envoi d’OTP simulé, outbox qui ne confirme pas l’envoi Kafka avant de marquer l’événement publié, aucune API pour administrer les zones/missions et aucune diffusion serveur temps réel vers les clients.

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

### E. Élevé — Gestion OTP non opérationnelle en environnement courant

`LoggingEmailService` n’envoie pas de message; il journalise que l’OTP n’a pas été transmis. `OtpService` stocke néanmoins son hash dans Redis et la route répond comme si la demande avait été acceptée. L’inscription crée immédiatement une session avec `emailVerified=false`; aucun parcours de vérification OTP n’est imposé avant connexion. Les routes OTP ne finalisent pas non plus une action telle qu’une vérification d’adresse ou une réinitialisation de mot de passe.

Configurer un vrai adaptateur email, définir les parcours associés à chaque `OtpPurpose`, ajouter une limitation par adresse/IP et ne pas présenter une vérification comme effective avant son rattachement au compte. Pour les erreurs d’envoi, afficher un état explicite au client.

**Fichiers :** `services/auth-service/src/main/java/com/resqnow/auth/service/LoggingEmailService.java`, `OtpService.java`, `AuthService.java`, `OtpController.java`.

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
- Le rate limiting observé est en mémoire (`policy: local`) et ses limites ne sont pas partagées entre plusieurs nœuds Kong. Les parcours sensibles (connexion, inscription, OTP) n’ont pas de règle différenciée visible.

**Fichier :** `infra/kong/kong.yml`, `infra/compose.yaml`.

### H. Moyen/élevé — Politiques CORS incohérentes entre gateway et services

Kong autorise `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS`. Les `SecurityConfig` d’`incident-service` et `geolocation-service` n’autorisent que `GET`, `POST`, `PATCH`, `OPTIONS`; un navigateur appelant directement ces services ne peut donc pas prévoler les routes `PUT`/`DELETE`. Le trafic normalement routé via Kong dépend de la politique du plugin global, configurée avec `origins: ["*"]` et `credentials: true`, qui n’est pas une allowlist d’origines restrictive. Les origines Spring ont par défaut `http://localhost:5173`, à distinguer des origines de déploiement.

Aligner les couches, configurer des origines explicites selon l’environnement et valider les requêtes OPTIONS réellement émises depuis l’origine frontend, en passant par Kong.

**Fichiers :** `services/incident-service/src/main/java/com/resqnow/incident/config/SecurityConfig.java`, `services/geolocation-service/src/main/java/com/resqnow/geolocation/config/SecurityConfig.java`, `infra/kong/kong.yml`.

### I. Moyen — Migrations et gestion du schéma non uniformes

- `incident-service` et `geolocation-service` activent Flyway, mais gardent `spring.jpa.hibernate.ddl-auto=update`; Hibernate peut donc modifier le schéma en dehors des migrations versionnées.
- `auth-service` a Flyway commenté et conserve également `ddl-auto=update`. L’initialisation des rôles et du compte administrateur est faite au démarrage par `RoleDataInitializer`.
- Les schémas PostGIS nécessitent des migrations testées avec la version réelle de PostgreSQL/PostGIS; H2 utilisé dans les tests auth ne vérifie pas ces opérations spatiales.

Utiliser Flyway comme source unique de vérité en production, régler Hibernate sur `validate`, créer une stratégie de migration versionnée pour auth-service et tester les migrations sur PostgreSQL/PostGIS.

**Fichiers :** `application.properties` des trois services, migrations de `incident-service` et `geolocation-service`, `RoleDataInitializer.java`.

### J. Moyen — Fonctionnalités spatiales déclarées sans parcours applicatif complet

- `rescue_zones` et `responder_missions` existent en base; des repositories proposent des opérations spatiales, mais aucune route HTTP ne permet de créer/administrer les zones ou d’enregistrer les missions/tracés.
- `ResponderMissionRepository.simplifyRoute` passe une tolérance à `ST_Simplify` sur une `LineString` EPSG:4326. Cette tolérance est une unité angulaire, pas une distance en mètres; choisir et documenter une projection métrique ou une tolérance géographique appropriée.
- Les colonnes `latitude`/`longitude` et `location` dans `incidents` représentent les mêmes coordonnées; leur maintien peut produire des données divergentes si une écriture n’actualise qu’une représentation.
- Le `CLUSTER` de V2 réorganise la table à cet instant; il ne maintient pas automatiquement le regroupement après les écritures ultérieures.

Ces fonctions ne doivent être présentées comme fonctionnalités disponibles du produit que lorsqu’elles ont un contrat API, des règles d’accès et des tests.

### K. Moyen — Résilience Kafka et supervision limitées au profil développement

- Compose utilise un seul nœud Kafka KRaft, réplication des topics à `1` et un seul Postgres/Redis; aucune tolérance à la perte d’un nœud.
- Les topics incidents et GPS sont déclarés dans le code; le listener GPS a un DLT et des reprises. Le document `docs/kafka-production.md` décrit une architecture cible multi-broker, mais elle n’est pas celle de `infra/compose.yaml`.
- Prometheus scrape les métriques Spring des trois services, mais aucune cible/exporter Kafka, PostgreSQL, Redis, règle d’alerte ou tableau de bord n’apparaît dans `prometheus.yml`.
- Les endpoints `/actuator/prometheus` sont permis sans authentification. À restreindre au réseau de supervision si exposés hors développement.
- Les événements incidents ne couvrent que `INCIDENT_CREATED` et `INCIDENT_RESOLVED` dans le service observé; annulation, acceptation et progression des secouristes ne produisent pas de notifications visibles. Aucun endpoint WebSocket/SSE de diffusion aux clients n’a été trouvé.

### L. Moyen — Volume des réponses et contrats API incomplets

Les listes d’incidents et d’utilisateurs ne sont pas paginées; les recherches dans des zones/incidents et les listes de sessions peuvent croître sans borne côté API. Ajouter pagination, filtres documentés et limites maximales. Aucun contrat OpenAPI n’a été trouvé dans le périmètre inspecté. `GET /{incidentId}/security-perimeter` renvoie un texte GeoJSON (`String`) plutôt qu’un objet GeoJSON typé, ce qui impose un parsing spécial côté client.

## 3. Architecture et fonctions vérifiées

### Authentification (`auth-service`, port interne 8081)

- Inscription, connexion par email/mot de passe et connexion sociale (Google/Facebook selon les verificateurs configurés).
- JWT d’accès RSA, durée configurée à 15 minutes; refresh token opaque conservé sous forme hashée et renouvelé lors d’un refresh.
- Déconnexion par session, déconnexion de toutes les sessions, consultation/révocation des sessions.
- Publication de la clé publique sous forme JWKS.
- OTP conservé dans Redis avec durée de vie de cinq minutes et compteur d’essais; livraison email non configurée.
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

### Infrastructure

- Docker Compose : PostgreSQL/PostGIS 16, Kafka 3.7 en KRaft mono-nœud, Redis 7, trois services, Kong DB-less et Prometheus.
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
| **P1** | Implémenter l’envoi d’email OTP et lier le parcours OTP à une action métier; limiter les abus. |
| **P1** | Aligner CORS et rate limits sur les clients et l’environnement déployé. |
| **P1** | Standardiser Flyway, passer Hibernate en `validate`, couvrir les migrations PostGIS et auth. |
| **P2** | Ajouter pagination/limites, contrat OpenAPI, métriques Kafka/Postgres/Redis et alertes. |
| **P2** | Ajouter les APIs de zones/missions uniquement si le produit/frontend en a besoin; clarifier unités et SRID des trajets. |
| **P2** | Préparer le profil de production multi-broker/DB/Redis conformément à `docs/kafka-production.md`; ne pas confondre ce plan avec Compose actuel. |

## 5. Vérification exécutée et limites

- `services/auth-service`: `.\mvnw.cmd test -q` — réussi.
- `services/incident-service`: `..\auth-service\mvnw.cmd test -q` — réussi.
- `services/geolocation-service`: `..\auth-service\mvnw.cmd test -q` — réussi.
- Les tests visibles comprennent un test de contexte auth, cinq tests incident et trois tests geolocation. Ils ne constituent pas une validation complète des contrôles d’accès, des migrations ni des requêtes contre PostGIS/Kafka réels.
- Pas de démarrage de Compose, test d’API bout en bout, profil de production, test de charge ou mesure `EXPLAIN ANALYZE` exécuté pour cet audit.

