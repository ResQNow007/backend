
Suivi GPS (ResponderMission) : savoir où le secouriste est réellement passé.
Navigation routière : calculer le chemin qu'il devrait emprunter pour rejoindre l'incident. 












Je souhaite implémenter complètement la fonctionnalité RescueZone dans mon application ResQNow, côté backend et frontend.

## 1. Objectif métier

RescueZone représente une zone géographique prédéfinie, délimitée par un polygone, à laquelle on associe un niveau de risque (LOW, MEDIUM, HIGH, CRITICAL) .

Ces zones permettent de :
- Identifier automatiquement la zone dans laquelle se trouve un incident.
- Informer les secouristes du niveau de risque géographique.
- Afficher les zones sur la carte.
- Filtrer les incidents par zone ou niveau de risque.
- Fournir à l'administrateur des informations pour la supervision géographique.

Ne pas confondre RescueZone avec une caserne (point GPS), un périmètre de sécurité d'incident (ST_Buffer) ou un parcours GPS de secouriste (LineString).

## 2. Backend (Spring Boot + PostGIS)

L'entité RescueZone existe déjà avec les champs :
id, name, riskLevel, description, createdAt et geom (Polygon, SRID 4326).

Faire évoluer l'implémentation si nécessaire avec :
- active : pour activer/désactiver une zone sans la supprimer.
- updatedAt : date de dernière modification.
- createdBy : administrateur créateur de la zone.

Implémenter :
- DTOs de création, modification et réponse.
- Un enum RiskLevel : LOW, MEDIUM, HIGH, CRITICAL.
- Controller, Service et Repository en respectant l'architecture existante.
- Création, consultation, modification et désactivation des zones.
- Validation des polygones : géométrie valide, fermée, non vide et SRID 4326.
- Échange des géométries au format GeoJSON.
- Conversion GeoJSON vers Polygon JTS côté backend.
- Retourner les zones avec leur géométrie GeoJSON pour Mapbox.

Endpoints souhaités :
- POST /api/v1/rescue-zones : créer une zone (ADMIN).
- GET /api/v1/rescue-zones : lister les zones (ADMIN, RESPONDER).
- GET /api/v1/rescue-zones/{id} : détails (ADMIN, RESPONDER).
- PUT /api/v1/rescue-zones/{id} : modifier (ADMIN).
- PATCH /api/v1/rescue-zones/{id}/deactivate : désactiver (ADMIN).

Ajouter les recherches spatiales PostGIS nécessaires :
- ST_Contains ou ST_Covers pour identifier la zone d'un incident.
- ST_Intersects pour rechercher les zones intersectant un périmètre.
- Réutiliser l'endpoint existant GET /api/v1/incidents/in-zone si possible.

Lors de la création d'un incident, identifier sa zone géographique et récupérer son niveau de risque . Ne pas confondre ce niveau avec la gravité propre de l'incident. Prévoir le cas où aucun polygone ne contient l'incident et celui où plusieurs zones correspondent.

Protéger les opérations avec les rôles existants. Ne pas introduire de nouveaux rôles.

## 3. Frontend (React Native / Mapbox)

Intégrer la fonctionnalité dans la page MapScreen.tsx existante, sans créer une carte indépendante.

ADMIN :
sur la tab admin ajouter apres la grid , dans la liste vertical apres gerer utilisateurs 
une nouvelle element 
- Gerer les Zones oú l'admin pourra 
  * Créer une zone :
   on lui affiche Afficher un formulaire avec nom, niveau de risque et description et polygone.
   polygone ouvrira une carte et il doit placer des marqueur pour delimiter le polygone de la zone 
   Permettre d'anuller ou de confirmer le polygone
   creer la zone
  * Permettre de modifier et désactiver les zones existantes.
  CRUD etc...

Afficher les zones sur la carte (couleur selon le niveau de risque) et leurs détails au clic.

RESPONDER :
- Consulter les zones actives sur la carte.
- Voir leur niveau de risque et leur description.
- Consulter les incidents situés dans une zone.
- Ne pas pouvoir créer, modifier ou supprimer des zones.

USER :
- Conserver les fonctionnalités actuelles de signalement.
- Ne pas autoriser la gestion des zones.
- Ne pas exposer les informations opérationnelles sensibles.

## 4. Affichage Mapbox

Ajouter une couche géographique dédiée `rescue-zones`, distincte des couches existantes

Utiliser GeoJSON comme source des polygones.

Différencier visuellement les niveaux de risque avec des couleurs :
- LOW : vert.
- MEDIUM : jaune.
- HIGH : orange.
- CRITICAL : rouge.

Ajouter une légende et permettre d'activer/désactiver l'affichage des zones.

Ne pas perturber le suivi GPS, les événements WebSocket ou les fonctionnalités existantes de MapScreen.

## 5. Contraintes importantes

- Commencer par analyser le code existant avant toute modification.
- Respecter les conventions, la structure et les technologies déjà utilisées.
- Réutiliser les composants, services, hooks et mécanismes d'authentification existants.
- Ne pas dupliquer les fonctionnalités déjà implémentées.
- Ne pas casser les fonctionnalités existantes des trois rôles.
- Gérer les erreurs, les chargements et les états vides.
- Ne pas utiliser de données fictives dans l'implémentation finale.


Implémenter la fonctionnalité de bout en bout, proprement et sans sur-ingénierie.
