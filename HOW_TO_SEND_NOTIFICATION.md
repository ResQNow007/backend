# Guide d'utilisation — Notification Service (`ResQNow`)

Ce document explique comment les autres microservices (`auth-service`, `incident-service`, `geolocation-service`, etc.) et les applications clientes (mobile/web) interagissent avec le service **`notification-service`** pour envoyer et recevoir des notifications push via Firebase Cloud Messaging (FCM).

---

## 1. Vue d'ensemble et points d'accès

| Environnement / Accès | URL / Adresse | Notes |
|---|---|---|
| **Interne Docker (service-à-service HTTP)** | `http://notification-service:8084` | Réseau `app-network`, pour `/events` et `/send-direct` (header `X-Internal-Api-Key` requis) |
| **Externe via Kong API Gateway** | `http://localhost:8080/api/v1/notifications/...` | Routes clients uniquement (`/health`, `/my`, `/devices`, `/preferences` — routes `/test` désactivées par défaut et non routées par Kong) |
| **Direct hôte (local uniquement)** | `http://127.0.0.1:8084` | Bound sur `127.0.0.1:${NOTIFICATION_PORT:-8084}` pour debug local uniquement |
| **Kafka (asynchrone — recommandé)** | `kafka:9092` | Topic principal : `notifications.events` (`KAFKA_TOPIC_NOTIFICATION_EVENTS`) |

### Flux déjà raccordés dans ResQNow
1. `incident-service` publie `INCIDENT_CREATED` sur `incident-events` via son outbox fiable (`OutboxRelay` avec claim PostgreSQL `SKIP LOCKED` et confirmation broker).
2. `geolocation-service` (`IncidentDispatchService`) consomme `INCIDENT_CREATED` de façon idempotente (`dispatched_incidents`), recherche les secouristes disponibles dans les rayons progressifs (`1, 3, 5, 10 km`) en excluant le créateur, publie `EventEnvelope` (`incident.nearby`, `target.type = RESPONDER`, `data.screen = IncidentDetail`) sur **`notifications.events`**, et publie le résultat (`DISPATCHED` / `NO_RESPONDERS_FOUND`) vers `incident-service` sur `incident-dispatch-results`.
3. `incident-service` publie également sur **`notifications.events`** (via outbox) lors des transitions d'intervention : `responder.accepted`, `responder.en_route`, `responder.arrived`, `responder.withdrawn`, `incident.resolved`, `incident.cancelled`.

### Topics Kafka utilisés
- **`notifications.events`** : topic principal consommé par `notification-service` (`group: notification-service-group`).
- **`notifications.retry`** : topic de réessai avec backoff exponentiel en cas d'erreur transitoire FCM.
- **`notifications.dlq`** : Dead Letter Queue pour les payloads invalides ou après épuisement des tentatives (`RETRY_MAX_ATTEMPTS=3`).

---

## 2. Comment les autres microservices envoient une notification

Il existe **deux façons** d'envoyer une notification depuis un autre service (`incident-service`, `geolocation-service`, `auth-service`, etc.) :

1. **Via Kafka (Asynchrone — Recommandé en production)** : découplage fort, tolérance aux pannes, pattern Outbox, backpressure et retry automatique.
2. **Via HTTP REST interne (Synchrone)** : simple appel `POST` vers `http://notification-service:8084/api/v1/notifications/events` ou `/send-direct`.

---

### Méthode A : Envoyer via Kafka (Recommandée)

Publiez un message JSON respectant l'**Event Envelope** sur le topic **`notifications.events`**.

#### Structure JSON de l'événement (`EventEnvelope`)

```json
{
  "event_id": "550e8400-e29b-41d4-a716-446655440000",
  "event_type": "incident.nearby",
  "version": 1,
  "producer": "geolocation-service",
  "occurred_at": "2026-12-03T13:30:00Z",
  "actor": {
    "user_id": "a1b2c3d4-0000-0000-0000-000000000001",
    "role": "USER"
  },
  "target": {
    "type": "RESPONDER",
    "responder_ids": [
      "b2c3d4e5-0000-0000-0000-000000000002",
      "c3d4e5f6-0000-0000-0000-000000000003"
    ]
  },
  "data": {
    "incident_id": "inc-98765",
    "description": "Accident sur l'avenue principale",
    "latitude": 48.8566,
    "longitude": 2.3522,
    "locale": "fr"
  }
}
```

#### Description des champs obligatoires

| Champ | Type | Obligatoire | Description |
|---|---|---|---|
| `event_id` | `string` | Oui | Identifiant unique de l'événement (UUID). Sert à garantir l'**idempotence** (`UNIQUE(event_id, user_id)`). |
| `event_type` | `string` | Oui | Type métier de la notification (ex. `incident.created`, `incident.nearby`, `responder.accepted`). |
| `version` | `int` | Non (défaut `1`) | Version du contrat d'événement. |
| `producer` | `string` | Oui | Nom du microservice émetteur (ex. `incident-service`, `geolocation-service`). |
| `occurred_at` | `string` (ISO-8601) | Non | Horodatage UTC de l'événement. |
| `actor` | `object` | Non | `{ "user_id": "...", "role": "..." }` — utilisateur à l'origine de l'action. |
| `target` | `object` | Oui | Destinataires ciblés (voir types de cibles ci-dessous). |
| `data` | `object` | Non | Données injectées dans les templates (`{{clé}}`) et transmises dans le champ `data` de la push FCM. Peut contenir `"locale": "fr"` ou `"en"`. |

#### Types de cibles (`target.type`) supportés

| `target.type` | Champ associé dans `target` | Usage |
|---|---|---|
| `USER` | `user_ids: ["uuid1", "uuid2"]` | Notifier un ou plusieurs utilisateurs par leur UUID (`auth-service`). |
| `RESPONDER` | `responder_ids: ["uuid1", ...]` (ou `user_ids`) | Notifier un ou plusieurs secouristes. |
| `ALL_USERS` | *(aucun tableau requis)* | Diffuser à tous les utilisateurs ayant au moins un appareil actif enregistré. |
| `DRIVER` / `STORE` / `ROLE` / `CITY` | `driver_ids` / `store_ids` / `roles` / `user_ids` | Compatibilité étendue si des IDs utilisateurs sont fournis. |

#### Exemple d'envoi depuis Spring Boot (Java 21 — `incident-service` / `geolocation-service`)

```java
package com.resqnow.incident.kafka;

import lombok.RequiredArgsConstructor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationPublisher {

    private static final String TOPIC_NOTIFICATIONS = "notifications.events";
    private final KafkaTemplate<String, Object> kafkaTemplate;

    public void notifyRespondersNearby(UUID incidentId, String description, List<UUID> responderIds) {
        Map<String, Object> payload = Map.of(
            "event_id", UUID.randomUUID().toString(),
            "event_type", "incident.nearby",
            "version", 1,
            "producer", "geolocation-service",
            "occurred_at", Instant.now().toString(),
            "target", Map.of(
                "type", "RESPONDER",
                "responder_ids", responderIds.stream().map(UUID::toString).toList()
            ),
            "data", Map.of(
                "incident_id", incidentId.toString(),
                "description", description != null ? description : "Urgence SOS",
                "locale", "fr"
            )
        );

        kafkaTemplate.send(TOPIC_NOTIFICATIONS, incidentId.toString(), payload);
    }

    public void notifyUserResponderAccepted(UUID victimUserId, UUID incidentId, String responderName) {
        Map<String, Object> payload = Map.of(
            "event_id", UUID.randomUUID().toString(),
            "event_type", "responder.accepted",
            "version", 1,
            "producer", "incident-service",
            "occurred_at", Instant.now().toString(),
            "target", Map.of(
                "type", "USER",
                "user_ids", List.of(victimUserId.toString())
            ),
            "data", Map.of(
                "incident_id", incidentId.toString(),
                "responder_name", responderName,
                "locale", "fr"
            )
        );

        kafkaTemplate.send(TOPIC_NOTIFICATIONS, victimUserId.toString(), payload);
    }
}
```

> **Conseil d'architecture :** Pour une fiabilité maximale (comme déjà fait dans `incident-service` avec `OutboxEvent`), enregistrez l'événement dans une table Outbox dans la même transaction que votre entité métier, puis laissez le relay le publier sur `notifications.events`.

---

### Méthode B : Envoyer via HTTP REST interne

Ces endpoints sont accessibles sur le réseau Docker interne (`http://notification-service:8084`) et ne sont **pas** exposés publiquement via Kong.
Si `NOTIFICATION_INTERNAL_API_KEY` est défini dans `.env`, ajoutez le header `X-Internal-Api-Key: <clé>` (ou un JWT `ADMIN`).

#### Option B1 — Pipeline complet par événement (`POST /api/v1/notifications/events`)
Applique la résolution de cibles, les préférences utilisateur, le rendu de template, l'idempotence, l'historique PostgreSQL, la file de workers et le retry Kafka.

```bash
curl -X POST http://notification-service:8084/api/v1/notifications/events \
  -H "Content-Type: application/json" \
  -d '{
    "event_id": "evt-sos-1001",
    "event_type": "responder.accepted",
    "producer": "incident-service",
    "target": {
      "type": "USER",
      "user_ids": ["129cce62-ba21-463f-be42-ef08e18e3c86"]
    },
    "data": {
      "responder_name": "Dr. Martin",
      "incident_id": "inc-42",
      "locale": "fr"
    }
  }'
```

#### Option B2 — Envoi direct immédiat (`POST /api/v1/notifications/send-direct`)
Envoie directement une notification push via FCM (contourne les templates et préférences). Accepte **soit** `user_id`, **soit** `push_token`, **soit** `topic`.

```bash
curl -X POST http://notification-service:8084/api/v1/notifications/send-direct \
  -H "Content-Type: application/json" \
  -d '{
    "user_id": "129cce62-ba21-463f-be42-ef08e18e3c86",
    "title": "Alerte urgente",
    "body": "Un secouriste arrive dans 3 minutes.",
    "data": {
      "incident_id": "inc-42",
      "screen": "IncidentDetail"
    },
    "sound": "default"
  }'
```

---

## 3. Templates pré-configurés et notifications dynamiques

Au démarrage, `notification-service` initialise automatiquement les templates suivants en base (`resqnow_notification.notification_templates`, en `fr` et `en`) :

| `event_type` | Catégorie de préférence | Variables disponibles (`data`) |
|---|---|---|
| `incident.created` | `incident_updates` | — |
| `incident.nearby` | `dispatch_alerts` | `{{description}}` |
| `incident.cancelled` | `incident_updates` | `{{incident_id}}` |
| `incident.resolved` | `incident_updates` | — |
| `responder.accepted` | `responder_updates` | `{{responder_name}}` |
| `responder.en_route` | `responder_updates` | — |
| `responder.arrived` | `responder_updates` | — |
| `responder.withdrawn` | `responder_updates` | — |
| `system.alert` | `system_alerts` | `{{title}}`, `{{message}}` |

### Événements personnalisés sans template en base
Si vous envoyez un `event_type` qui n'existe pas dans `notification_templates`, le service utilise automatiquement `data.title` et `data.body` (ou `data.message`) s'ils sont fournis :

```json
{
  "event_id": "evt-custom-1",
  "event_type": "custom.info",
  "producer": "auth-service",
  "target": { "type": "USER", "user_ids": ["..."] },
  "data": {
    "title": "Sécurité du compte",
    "body": "Une nouvelle connexion a été détectée."
  }
}
```

---

## 4. Endpoints pour l'application mobile / frontend (via Kong `:8080`)

Toutes les routes ci-dessous nécessitent un token JWT valide (`Authorization: Bearer <accessToken>`) émis par `auth-service` (sauf `/health` et `/test/*`).

### Enregistrer le token FCM d'un appareil
L'application mobile doit appeler cet endpoint après le login et lors du rafraîchissement du token FCM :

```http
POST http://localhost:8080/api/v1/notifications/devices
Authorization: Bearer <accessToken>
Content-Type: application/json

{
  "device_id": "device-uuid-or-install-id",
  "platform": "android",
  "push_token": "fcm_device_registration_token",
  "app_version": "1.0.0",
  "device_name": "Samsung Galaxy S24"
}
```

### Lister ou supprimer un appareil (ex. lors de la déconnexion)
- `GET http://localhost:8080/api/v1/notifications/devices`
- `DELETE http://localhost:8080/api/v1/notifications/devices/{device_id}`

### Consulter l'historique des notifications de l'utilisateur
- `GET http://localhost:8080/api/v1/notifications/my?limit=20&offset=0`

### Lire et mettre à jour les préférences de notification
- `GET http://localhost:8080/api/v1/notifications/preferences`
- `PUT http://localhost:8080/api/v1/notifications/preferences`

```json
{
  "incident_updates": true,
  "dispatch_alerts": true,
  "responder_updates": true,
  "system_alerts": true
}
```

---

## 5. Idempotence, retries et gestion des tokens invalides

1. **Idempotence** : La table `notifications` possède une contrainte unique sur `(event_id, user_id)`. Si Kafka redélivre un événement déjà traité pour le même utilisateur, aucune notification push en double n'est envoyée.
2. **Backpressure & Worker Pool** : Les jobs sont placés dans une file bornée (`QUEUE_SIZE=1000`) consommée par un pool de goroutines (`WORKER_COUNT=4`). L'offset Kafka n'est commité qu'une fois toutes les tâches de l'événement traitées.
3. **Retries & DLQ** :
   - Erreur transitoire FCM (`QuotaExceeded`, `Unavailable`, timeout réseau) → republié sur `notifications.retry` avec backoff exponentiel (`1s` → `2s` → `4s`, max `30s` + jitter) jusqu'à `3` tentatives, puis envoyé vers `notifications.dlq`.
   - Token FCM expiré ou révoqué (`Unregistered` / `InvalidArgument`) → l'appareil est automatiquement désactivé (`is_active = false`) en base de données.
