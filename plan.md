# Cahier des charges technique — ResQNow
## Backend Microservices

Version : 1.0  
Type : Application mobile de gestion et de coordination des urgences  
Architecture : Microservices  
Backend : Java 21 + Spring Boot  
Conteneurisation : Docker + Docker Compose

---

# 1. Présentation du projet

ResQNow est une application mobile qui permet à une personne confrontée à une situation d'urgence de déclencher un SOS et d'être mise en relation avec les secouristes disponibles à proximité.

Le système doit permettre de localiser les incidents, rechercher les secouristes les plus proches, notifier plusieurs secouristes, gérer leurs acceptations et suivre leurs déplacements en temps réel jusqu'à l'intervention.

Le backend doit être développé sous forme d'une architecture microservices indépendante, sécurisée, évolutive et conteneurisée.

## 1.1 Objectifs principaux

- Gérer les utilisateurs et les secouristes.
- Gérer l'authentification et les autorisations.
- Permettre la création et la gestion des incidents SOS.
- Localiser les utilisateurs et les secouristes.
- Rechercher les secouristes disponibles à proximité.
- Permettre à plusieurs secouristes de participer à un même incident.
- Envoyer des notifications push.
- Assurer le suivi GPS en temps réel.
- Gérer le cycle de vie complet d'une intervention.

# 2. Architecture générale

Le backend adoptera une architecture microservices.

Chaque microservice devra :
- Posséder sa propre logique métier.
- Exposer ses fonctionnalités via des API REST ou des événements.
- Être indépendant des autres services.
- Posséder sa propre base de données logique.
- Être déployable et conteneurisable indépendamment.

## 2.1 Microservices

### 1. API Gateway

Kong gateway 

### 2. Auth Service

Responsabilité : gestion des utilisateurs, de l'authentification et des autorisations.

Fonctionnalités :

- Inscription des utilisateurs.
- Connexion et déconnexion.
- Gestion des mots de passe avec BCrypt.
- Génération des access tokens JWT.
- Renouvellement des tokens.
- Révocation des sessions.
- Gestion des rôles et permissions.
- Consultation et modification du profil.
- Gestion des comptes suspendus ou bannis.
- Gestion des sessions actives.

Rôles :
- USER : utilisateur normal.
- RESPONDER : secouriste.
- ADMIN : administrateur.

Le service doit utiliser Spring Security et JWT.

Les autres microservices doivent pouvoir vérifier les JWT sans devoir contacter Auth Service à chaque requête.

### 3. Incident Service

Responsabilité : gestion du cycle de vie des incidents et des interventions.

Fonctionnalités :

- Création d'un incident SOS.
- Consultation des détails d'un incident.
- Consultation des incidents à proximité.
- Gestion des participants à un incident.
- Acceptation d'une intervention.
- Refus d'une intervention.
- Annulation d'un incident.
- Mise à jour du statut d'une intervention.
- Clôture d'un incident.
- Consultation des secouristes participants.
- Vérification des règles métier.
- Prévention des acceptations concurrentes invalides.

Un incident peut être associé à plusieurs secouristes.

Le système ne doit pas considérer qu'un incident est terminé dès qu'un premier secouriste accepte l'intervention.

### 4. Geolocation Service

Responsabilité : gestion des positions GPS et des recherches géographiques.

Fonctionnalités :

- Enregistrement de la dernière position GPS d'un utilisateur.
- Mise à jour périodique des positions des secouristes.
- Gestion de la disponibilité géographique des secouristes.
- Recherche des secouristes proches d'un incident.
- Calcul des distances.
- Filtrage des positions obsolètes.
- Recherche dans un rayon configurable.
- Gestion de l'élargissement progressif du rayon de recherche.

Technologies :
- PostgreSQL.
- PostGIS.
- Spring Data JPA.
- Requêtes SQL spatiales si nécessaire.

Les positions doivent être enregistrées au format géographique POINT avec le système de coordonnées SRID 4326.

Une position datant de plus de 90 secondes sera considérée comme obsolète pour le dispatch initial.

### 5. Notification Service

Responsabilité : gestion et distribution des notifications.

Fonctionnalités :

- Envoi de notifications push avec Firebase Cloud Messaging.
- Notification des secouristes lorsqu'un nouvel incident est disponible.
- Notification lorsqu'un secouriste accepte une intervention.
- Notification des changements de statut.
- Notification de l'arrivée d'un secouriste.
- Gestion des tokens FCM.
- Gestion des erreurs d'envoi.
- Historique des notifications envoyées.

Les notifications ne doivent pas constituer la source de vérité des données. L'application doit toujours pouvoir récupérer les informations actualisées depuis les API.

### 6. Realtime Service

Responsabilité : communication en temps réel entre les utilisateurs et les secouristes.

Fonctionnalités :

- Gestion des connexions WebSocket.
- Diffusion des positions GPS des secouristes participants.
- Diffusion des changements de statut des incidents.
- Notification en temps réel des nouvelles acceptations.
- Gestion des abonnements aux incidents.
- Vérification des autorisations avant toute souscription.
- Gestion de la déconnexion et reconnexion des clients.

Technologies :
- Spring WebSocket.
- STOMP si nécessaire.

# 3. Communication entre les microservices

Deux mécanismes de communication seront utilisés.

## 3.1 Communication synchrone

REST API avec HTTP/JSON.

Utilisation :
- API Gateway vers les microservices.
- Auth Service vers les services nécessitant des informations de compte.
- Incident Service vers Geolocation Service pour rechercher les secouristes proches.
- Communication entre services lorsque la réponse est immédiatement nécessaire.

## 3.2 Communication asynchrone

Apache Kafka sera utilisé pour diffuser les événements métier.

Exemples d'événements :

- incident.created
- incident.cancelled
- incident.resolved
- responder.accepted
- responder.declined
- responder.arrived
- responder.location.updated

Exemple de fonctionnement :

1. Un utilisateur crée un SOS.
2. Incident Service enregistre l'incident.
3. Incident Service publie l'événement incident.created.
4. Geolocation Service identifie les secouristes proches.
5. Notification Service envoie les notifications.
6. Les secouristes reçoivent les notifications sur leurs appareils.

Les événements doivent contenir les identifiants nécessaires, les données utiles et un horodatage.

Prévoir une gestion de l'idempotence pour éviter de traiter plusieurs fois le même événement.

# 4. Modèle de données

Chaque microservice doit être propriétaire de ses données.

Les autres services ne doivent jamais accéder directement à ses tables.

## 4.1 Auth Service

Table : users

- id : UUID, PK
- full_name : VARCHAR
- email : VARCHAR, UNIQUE
- phone_number : VARCHAR
- password_hash : VARCHAR
- role : ENUM(USER, RESPONDER, ADMIN)
- account_status : ENUM(ACTIVE, SUSPENDED, BANNED)
- suspended_until : TIMESTAMP, nullable
- suspension_reason : TEXT, nullable
- created_at : TIMESTAMP
- updated_at : TIMESTAMP

Table : sessions

- id : UUID, PK
- user_id : UUID
- refresh_token_hash : VARCHAR
- device_id : VARCHAR
- device_name : VARCHAR
- expires_at : TIMESTAMP
- revoked_at : TIMESTAMP, nullable
- created_at : TIMESTAMP

## 4.2 Incident Service

Table : incidents

- id : UUID, PK
- user_id : UUID
- description : TEXT
- latitude : DOUBLE
- longitude : DOUBLE
- status : ENUM(SEARCHING, IN_PROGRESS, RESOLVED, CANCELLED)
- created_at : TIMESTAMP
- resolved_at : TIMESTAMP, nullable

Table : incident_responders

- id : UUID, PK
- incident_id : UUID
- responder_id : UUID
- status : ENUM(ACCEPTED, EN_ROUTE, ARRIVED, WITHDRAWN)
- accepted_at : TIMESTAMP
- arrived_at : TIMESTAMP, nullable

Contrainte :
- Un secouriste ne peut être enregistré qu'une seule fois pour un même incident.
- Un incident peut posséder plusieurs participants.
- Une intervention résolue ne doit plus accepter de nouveaux participants.

## 4.3 Geolocation Service

Table : user_locations

- user_id : UUID, PK
- location : GEOGRAPHY(POINT, 4326)
- accuracy : DOUBLE
- updated_at : TIMESTAMP

Table : responder_availability

- responder_id : UUID, PK
- is_available : BOOLEAN
- updated_at : TIMESTAMP

Les positions doivent être indexées avec un index spatial GiST.

L'application MVP conservera uniquement la dernière position connue de chaque utilisateur.

## 4.4 Notification Service

Table : device_tokens

- id : UUID, PK
- user_id : UUID
- token : TEXT
- platform : ENUM(ANDROID, IOS)
- created_at : TIMESTAMP
- updated_at : TIMESTAMP

Table : notifications

- id : UUID, PK
- user_id : UUID
- title : VARCHAR
- body : TEXT
- type : VARCHAR
- reference_id : UUID
- status : ENUM(PENDING, SENT, FAILED, READ)
- created_at : TIMESTAMP
- sent_at : TIMESTAMP, nullable

# 5. Cycle de vie d'un incident

## 5.1 Création d'un incident

1. L'utilisateur authentifié déclenche un SOS.
2. L'application récupère sa position GPS.
3. Elle transmet la latitude, la longitude et la description.
4. Incident Service valide la demande.
5. L'incident est enregistré avec le statut SEARCHING.
6. L'événement incident.created est publié.

## 5.2 Recherche des secouristes

Le système doit rechercher les secouristes disponibles autour de l'incident.

Rayons de recherche configurables :

- Premier niveau : 1 km.
- Deuxième niveau : 3 km.
- Troisième niveau : 5 km.
- Quatrième niveau : 10 km.

Le rayon doit être élargi progressivement si aucun secouriste n'accepte l'intervention.

Les secouristes doivent être :
- De rôle RESPONDER.
- Disponibles.
- Localisés récemment.
- Situés dans le rayon de recherche.

Un même secouriste ne doit pas recevoir plusieurs fois la même notification pour un même incident.

## 5.3 Acceptation d'une intervention

Un secouriste peut accepter ou refuser un incident.

Plusieurs secouristes peuvent accepter le même incident.

Lorsqu'un secouriste accepte :
- Une participation est créée.
- Le statut de sa participation devient ACCEPTED.
- L'incident passe à IN_PROGRESS dès la première acceptation.
- La victime est informée.
- Les autres secouristes sont informés de la mise à jour.

La vérification et l'enregistrement de l'acceptation doivent être réalisés dans une transaction afin d'éviter les incohérences en cas de requêtes simultanées.

## 5.4 Suivi de l'intervention

Les secouristes participants transmettent périodiquement leurs positions GPS.

Realtime Service diffuse ces positions aux utilisateurs autorisés associés à l'incident.

Les statuts possibles d'une participation :

- ACCEPTED : intervention acceptée.
- EN_ROUTE : secouriste en route.
- ARRIVED : secouriste arrivé.
- WITHDRAWN : secouriste retiré de l'intervention.

## 5.5 Résolution de l'incident

L'incident peut être marqué comme RESOLVED lorsque l'intervention est terminée.

Le système doit :
- Enregistrer la date de résolution.
- Informer les participants.
- Informer l'utilisateur ayant déclenché le SOS.
- Arrêter les mises à jour de tracking associées.
- Empêcher de nouvelles acceptations.

# 6. API REST

Toutes les API doivent être exposées à travers API Gateway.

Préfixe général : /api/v1

## 6.1 Auth Service

POST /api/v1/auth/register  
Inscription d'un utilisateur.

POST /api/v1/auth/login  
Authentification.

POST /api/v1/auth/refresh  
Renouvellement du token.

POST /api/v1/auth/logout  
Déconnexion et révocation de session.

GET /api/v1/auth/me  
Récupération du profil connecté.

PATCH /api/v1/auth/me  
Modification du profil.

## 6.2 Incident Service

POST /api/v1/incidents  
Création d'un incident SOS.

GET /api/v1/incidents/{id}  
Consultation des détails d'un incident.

GET /api/v1/incidents/my  
Consultation des incidents créés par l'utilisateur connecté.

GET /api/v1/incidents/{id}/responders  
Consultation des secouristes participants.

POST /api/v1/incidents/{id}/accept  
Acceptation d'un incident par un secouriste.

POST /api/v1/incidents/{id}/decline  
Refus d'un incident.

PATCH /api/v1/incidents/{id}/responders/status  
Modification du statut de participation.

PATCH /api/v1/incidents/{id}/resolve  
Résolution de l'incident.

PATCH /api/v1/incidents/{id}/cancel  
Annulation d'un incident.

## 6.3 Geolocation Service

POST /api/v1/locations  
Enregistrement ou mise à jour de la position GPS.

GET /api/v1/locations/responders/nearby  
Recherche des secouristes disponibles à proximité.

PATCH /api/v1/responders/availability  
Modification de la disponibilité d'un secouriste.

## 6.4 Notification Service

POST /api/v1/devices/register  
Enregistrement d'un token FCM.

DELETE /api/v1/devices/{id}  
Suppression d'un appareil enregistré.

GET /api/v1/notifications  
Historique des notifications.

PATCH /api/v1/notifications/{id}/read  
Marquer une notification comme lue.

## 6.5 Realtime Service

WebSocket : /ws

Les clients doivent pouvoir s'abonner aux événements d'un incident uniquement s'ils sont autorisés à le consulter.

Événements diffusés :

- incident.updated
- responder.accepted
- responder.location.updated
- responder.status.updated
- incident.resolved

# 7. Sécurité

Le backend doit intégrer les mécanismes suivants :

- Spring Security.
- Authentification JWT.
- Mots de passe hashés avec BCrypt.
- Gestion des rôles et autorisations.
- Validation des données entrantes.
- Protection contre les accès non autorisés.
- Rate Limiting au niveau API Gateway.
- CORS correctement configuré.
- Protection des endpoints internes.
- Gestion des sessions et révocation des refresh tokens.
- Vérification de la propriété des ressources.
- Validation des abonnements WebSocket.
- Secrets et clés stockés dans des variables d'environnement, jamais dans Git.

Les utilisateurs ne doivent pas pouvoir consulter librement les positions GPS des autres utilisateurs.

La localisation doit être partagée uniquement dans le cadre d'une intervention autorisée.

# 8. Technologies et dépendances

## Backend

- Java 21.
- Spring Boot 3.x.
- Spring Web.
- Spring Security.
- Spring Data JPA.
- Spring Validation.
- Spring Cloud Gateway.
- Spring WebSocket.
- Spring Kafka.
- Spring Boot Actuator.
- Hibernate.
- Flyway.
- Maven.

## Bases de données

- PostgreSQL.
- PostGIS.
- Une base logique indépendante par microservice.
- Index spatiaux GiST.

## Infrastructure

- Docker.
- Docker Compose.
- Apache Kafka.
- Firebase Cloud Messaging.

## Tests

- JUnit 5.
- Mockito.
- Spring Boot Test.
- Testcontainers.
- Postman.

# 9. Architecture Docker

Tous les services doivent être conteneurisés.

Structure proposée :

resqnow-backend/
│
├── api-gateway/
├── auth-service/
├── incident-service/
├── geolocation-service/
├── notification-service/
├── realtime-service/
│
├── infrastructure/
│   ├── postgres/
│   ├── kafka/
│   └── docker-compose.yml
│
├── docs/
│   ├── architecture.md
│   ├── api-specification.md
│   ├── database-schema.md
│   └── events.md
│
├── .env.example
├── .gitignore
└── README.md

Docker Compose doit permettre de démarrer l'ensemble de l'infrastructure.

Services à conteneuriser :
- API Gateway.
- Auth Service.
- Incident Service.
- Geolocation Service.
- Notification Service.
- Realtime Service.
- PostgreSQL avec PostGIS.
- Kafka.

Chaque microservice doit avoir :
- Son propre Dockerfile.
- Ses propres variables d'environnement.
- Son propre port interne.
- Son endpoint de health check.
- Sa configuration de connexion à sa base de données.

Les services doivent communiquer via le réseau Docker interne.

Les bases de données et les données Kafka doivent utiliser des volumes persistants.

# 10. Organisation du code

Chaque microservice doit suivre une architecture en couches, inspirée de l'architecture hexagonale.

Organisation recommandée :

src/main/java/com/resqnow/[service]/
│
├── domain/
│   ├── model/
│   ├── enums/
│   ├── repository/
│   └── exception/
│
├── application/
│   ├── service/
│   ├── usecase/
│   └── dto/
│
├── infrastructure/
│   ├── persistence/
│   ├── messaging/
│   ├── security/
│   └── config/
│
├── presentation/
│   ├── controller/
│   ├── request/
│   ├── response/
│   └── exception/
│
└── [Service]Application.java

Principes :
- Séparation des responsabilités.
- Faible couplage entre les couches.
- Logique métier indépendante du framework autant que possible.
- Injection de dépendances par constructeur.
- DTO pour les échanges HTTP.
- Entités JPA isolées des contrats API.
- Gestion centralisée des exceptions.
- Validation des entrées.
- Tests unitaires et d'intégration.

# 11. Exigences non fonctionnelles

## Performance

- Les recherches géographiques doivent exploiter les index spatiaux.
- Les API doivent éviter les requêtes inutiles.
- Les communications asynchrones doivent être utilisées pour les traitements non bloquants.
- Les positions GPS ne doivent pas être stockées inutilement dans l'historique au MVP.

## Fiabilité

- Gestion des erreurs interservices.
- Timeouts sur les appels HTTP.
- Idempotence des consommateurs Kafka.
- Transactions sur les opérations critiques.
- Gestion des connexions WebSocket.
- Persistance des données importantes.

## Maintenabilité

- Code organisé par domaine métier.
- Documentation Swagger/OpenAPI.
- Migrations versionnées avec Flyway.
- Tests automatisés.
- Logs structurés.
- Configuration externe aux applications.

# 12. Périmètre du MVP

Les fonctionnalités suivantes sont prioritaires :

1. Inscription et authentification.
2. Gestion des rôles USER et RESPONDER.
3. Création d'un incident SOS.
4. Enregistrement des positions GPS.
5. Recherche géographique des secouristes.
6. Élargissement progressif du rayon.
7. Acceptation et refus d'une intervention.
8. Participation de plusieurs secouristes au même incident.
9. Notifications push FCM.
10. Suivi GPS en temps réel.
11. Gestion des statuts des interventions.
12. Résolution et annulation des incidents.

# 13. Évolutions futures

Les fonctionnalités suivantes ne sont pas indispensables pour la première version :

- Gestion des hôpitaux et centres de soins.
- Localisation des ambulances.
- Affectation intelligente des ambulances.
- Calcul des itinéraires et estimation des temps d'arrivée.
- Analyse des zones à forte fréquence d'accidents.
- Tableau de bord administratif.
- Statistiques sur les interventions.
- Historique complet des déplacements GPS.
- Gestion des équipes de secouristes.
- Vérification et validation des profils des secouristes.
- Intégration de services d'urgence officiels.

# 14. Critères de validation

Le backend sera considéré comme fonctionnel lorsque le scénario suivant pourra être exécuté :

1. Un utilisateur peut créer un compte et se connecter.
2. Un secouriste peut créer un compte et activer sa disponibilité.
3. Le secouriste transmet sa position GPS.
4. Un utilisateur déclenche un SOS.
5. Le backend enregistre l'incident.
6. Le système recherche les secouristes proches.
7. Les secouristes concernés reçoivent une notification.
8. Plusieurs secouristes peuvent accepter le même incident.
9. La victime peut consulter les secouristes participants.
10. Les positions GPS sont diffusées en temps réel.
11. Les secouristes peuvent modifier leurs statuts.
12. L'incident peut être résolu ou annulé.
13. Les utilisateurs non autorisés ne peuvent pas accéder aux données de localisation.

**Résultat attendu :** un backend microservices Spring Boot fonctionnel, sécurisé, documenté, testé et entièrement exécutable avec Docker Compose.