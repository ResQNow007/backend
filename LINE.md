# Zones de secours, missions des secouristes et lignes sur la carte

## En bref

Ces deux entités spatiales ne représentent pas la même chose :

| Entité | Ce qu’elle représente | Géométrie | À quoi elle sert |
|---|---|---|---|
| `RescueZone` | Une zone géographique de secours ou de risque, définie à l’avance | Un polygone PostGIS | Rechercher les incidents dans une zone ou déterminer quelles zones contiennent/intersectent un point ou un périmètre |
| `ResponderMission` | La participation d’un secouriste à un incident précis et son suivi GPS | Une ligne PostGIS construite avec les positions GPS reçues | Conserver la position et le parcours réellement enregistrés pendant la mission, puis les exposer au suivi temps réel |

Une ligne visible sur la carte n’est donc pas un itinéraire routier calculé jusqu’à l’incident. C’est une trace construite à partir des positions GPS successives du secouriste.

## `RescueZone` : une zone géographique préétablie

`RescueZone` est mappée sur la table PostGIS `rescue_zones`. Elle possède un identifiant, un nom, un niveau de risque (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`), une description, une date de création et `geom`, un `Polygon` en SRID 4326 (longitude/latitude). Le schéma et son index spatial GiST sont déclarés dans `services/incident-service/src/main/resources/db/migration/V2__spatial_incident.sql`.

Le backend fournit plusieurs opérations spatiales autour de ces polygones :

- `RescueZoneRepository.findZonesContainingPoint` utilise `ST_Contains` pour trouver les zones contenant un point.
- `RescueZoneRepository.findZonesIntersectingBuffer` utilise `ST_Intersects` avec un tampon exprimé en mètres pour trouver les zones qui croisent un périmètre.
- `IncidentRepository.findActiveIncidentsInZonesByRiskLevel` utilise `ST_Within` pour retourner les incidents actifs à l’intérieur des zones d’un niveau de risque demandé.
- Cette dernière recherche est exposée par `GET /api/v1/incidents/in-zone` (rôle secouriste ou administrateur).

Ces zones sont des polygones de référence; elles ne sont pas créées lorsqu’un secouriste accepte une mission et ne contiennent pas le parcours du secouriste. Dans `MapScreen.tsx`, les données de `RescueZone` ne sont pas chargées ni dessinées : cette carte affiche les incidents, les positions de secouristes et les lignes de mission.

À ne pas confondre avec le **périmètre de sécurité d’un incident** : celui-ci est généré séparément à la demande par `ST_Buffer` autour de la position de l’incident et fourni par `GET /api/v1/incidents/{incidentId}/security-perimeter`. Ce buffer n’est pas une `RescueZone`.

## `ResponderMission` : le suivi d’une intervention

`ResponderMission` est mappée sur `responder_missions`. Une ligne représente le lien entre un `responderId` et un `incidentId`, avec notamment :

- `startedAt` et, lorsque la mission est terminée ou abandonnée, `completedAt`;
- la dernière position reçue (`lastLatitude`, `lastLongitude`, précision et date);
- `sequence`, qui augmente à chaque position acceptée;
- `routeRaw`, une géométrie PostGIS `LineString(4326)` qui accumule les positions;
- `routeSimplified`, un champ prévu pour une ligne simplifiée.

La migration impose une contrainte unique sur le couple secouriste/incident. Le repository sait calculer la longueur du parcours en mètres et convertir `routeRaw` en GeoJSON. Il contient également une opération `ST_Simplify` pour `routeSimplified`; cependant, le parcours renvoyé et affiché par le code actuel est `routeRaw`, pas `routeSimplified`.

### Création et fin de la mission

Quand le secouriste appelle `POST /api/v1/incidents/{incidentId}/accept`, `IncidentService.accept` crée le participant avec le statut `ACCEPTED`, passe l’incident de `SEARCHING` à `IN_PROGRESS` et crée une `ResponderMission` vide. La création de cette mission ne calcule pas de route et ne dessine pas encore de ligne.

Une mission est fermée lorsque le secouriste passe au statut `WITHDRAWN`, ou lorsque l’incident est résolu/annulé et que les missions ouvertes sont fermées. Les positions GPS ne sont plus ajoutées à une mission terminée.

## D’où viennent les lignes visibles sur la carte ?

Le parcours se construit par étapes :

1. **Le mobile sélectionne la mission active.** Dans `HomeScreen.tsx`, un secouriste connecté qui participe à un incident `IN_PROGRESS` (et n’est pas `WITHDRAWN`) transmet l’identifiant de cet incident au hook `useLocation`. Le suivi GPS démarre lorsque le secouriste est disponible.
2. **Le mobile envoie ses coordonnées.** `useLocation` transmet les positions GPS périodiquement. Pour une mission active, il appelle `LocationApis.streamLocation` avec l’identifiant de l’incident; les coordonnées viennent de la localisation réelle de l’appareil, pas de positions simulées par `MapScreen`.
3. **Le service de géolocalisation publie un événement Kafka.** `GeolocationService.streamLocation` envoie l’événement sur le topic `gps-locations`.
4. **Le service d’incidents met à jour la mission.** `MissionGpsConsumer` retrouve la mission ouverte du secouriste et de l’incident, vérifie que l’incident est toujours `IN_PROGRESS`, ignore les positions en double ou en retard, met à jour la dernière position et ajoute le point à `routeRaw`. Il calcule ensuite la longueur et récupère la ligne en GeoJSON.
5. **Le backend transmet le nouveau parcours.** La mise à jour est diffusée par WebSocket sous la forme `responder.location.updated`, avec la position et, si elle existe, `routeGeoJson`.
6. **La carte affiche la ligne.** `MapScreen.tsx` obtient les parcours soit dans le snapshot REST `GET /api/v1/incidents/{incidentId}/tracking`, soit dans les événements WebSocket. Il transmet les données GeoJSON à la WebView Mapbox, qui les dessine dans la source `mission-routes` avec le calque `mission-routes-layer` (trait vert/bleu canard de 4 px).

Le snapshot de suivi n’est chargé que pour les incidents `IN_PROGRESS`. La carte se resynchronise aussi périodiquement (toutes les 30 secondes) et lors des mises à jour d’incident. Les événements WebSocket mettent à jour le parcours sans attendre le prochain rafraîchissement REST.

La ligne apparaît donc **après acceptation dès que des positions GPS de la mission sont reçues**. À l’acceptation seule, la mission existe mais son parcours est vide. En l’absence de permission GPS, de suivi actif, de connexion ou de données GPS valides, aucune nouvelle ligne ne peut être construite. Le premier point est dupliqué pour initialiser un `LineString`; une ligne visuellement distincte nécessite ensuite des positions successives différentes.

## Rôle de la carte et informations affichées

Dans `MapScreen.tsx`, les secouristes affectés sont représentés par un marqueur, déplacé avec la dernière position GPS. La ligne GeoJSON est le parcours accumulé séparément. Le popup du marqueur peut aussi afficher la distance directe vers l’incident, la longueur du parcours enregistré et l’ancienneté de la dernière position.

La **distance directe** est calculée entre la dernière position et l’incident. La **longueur du parcours** est la longueur de `routeRaw` mesurée sur la géographie terrestre (`ST_Length(route_raw::geography)`). Ni l’une ni l’autre ne fournit un itinéraire routier ou des instructions de navigation.

En résumé : `RescueZone` répond à « dans quel périmètre géographique se trouve cet incident ? »; `ResponderMission` et sa ligne répondent à « où le secouriste a-t-il été pendant cette intervention ? ».