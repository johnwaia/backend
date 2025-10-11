# IDFM Departures Demo (Spring Boot + PRIM/Navitia)

Une mini-appli Spring Boot qui interroge l’API **PRIM Île-de-France Mobilités (Navitia)** pour afficher les **prochains départs** (métro/RER/transilien/bus) d’un **stop_point** ou d’une **stop_area**.  
Elle expose des endpoints REST et une page front `index.html` prête à l’emploi.

---

## Sommaire

- [Fonctionnalités](#fonctionnalités)
- [Architecture & Fichiers](#architecture--fichiers)
- [Prérequis](#prérequis)
- [Configuration](#configuration)
- [Lancer l’application](#lancer-lapplication)
- [Endpoints](#endpoints)
- [Front Web](#front-web)
- [Format DTO `DepartureView`](#format-dto-departureview)
- [Exemples d’appels](#exemples-dappels)
- [Dépannage (FAQ)](#dépannage-faq)
- [Qualité & Commit](#qualité--commit)
- [Évolutions possibles](#évolutions-possibles)
- [Licence](#licence)

---

## Fonctionnalités

- **Barre de recherche unifiée** : saisie d’un **nom**, d’un **numéro** (`22010`), d’un **`stop_point:IDFM:...`** ou d’un **`stop_area:IDFM:...`**.
- Endpoint **`/api/resolve`** “intelligent” qui :
  - détecte le type de saisie,
  - **route** automatiquement vers les bons appels PRIM,
  - **propose des suggestions** (`places`) si l’ID est introuvable.
- Endpoints “brut” (JSON PRIM) et “vue” **DTO** épurée pour le front.
- **Page HTML** avec tableau lisible des départs + **Option 2**: liste des `stop_points` **regroupés** par station, avec “chips” de différenciation (ID court, quai Netex, mode, coordonnées).
- **Gestion d’erreurs claire** : 404 PRIM ⇒ suggestions, 5xx PRIM ⇒ 502.

---

## Architecture & Fichiers

```
src/main/java/com/example/demo/
  DemoApplication.java
  controller/
    TransportController.java
  services/
    TransportService.java
    DepartureMapper.java
  view/
    DepartureView.java
  config/
    PrimClientConfig.java
    NotFoundOnPrimException.java
    UpstreamPrimException.java

src/main/resources/
  application.properties
  static/
    index.html
```

- `PrimClientConfig` : configuration WebClient (base URL PRIM + API key).
- `TransportService` : appels PRIM (stop_point/stop_area/places).
- `TransportController` : endpoints REST, y compris `/api/resolve`.
- `DepartureMapper` : mappe le JSON PRIM vers `DepartureView`.
- `index.html` : front minimaliste (recherche, tableau, accordéon par station).

---

## Prérequis

- Java 21+ (ou 17 si votre build l’autorise, à ajuster)
- Maven 3.9+ (ou `mvnw`)
- Une **clé PRIM Île-de-France Mobilités** valide

---

## Configuration

Dans `src/main/resources/application.properties` :

```properties
# PRIM / Navitia
prim.base-url=https://prim.iledefrance-mobilites.fr/marketplace/v2
prim.api-key=YOUR_PRIM_API_KEY_HERE

# (Optionnel) port de l'app
server.port=8080
```

Vous pouvez aussi passer la clé par variable d’environnement (recommandé) :

```bash
export PRIM_API_KEY=xxxxxxxxxxxxxxxx
# et dans application.properties :
# prim.api-key=${PRIM_API_KEY}
```

---

## Lancer l’application

Depuis la racine du projet :

```bash
# Démarrage (Maven)
mvn spring-boot:run

# ou avec wrapper
./mvnw spring-boot:run
```

L’appli écoute par défaut sur `http://localhost:8080`.

---

## Endpoints

### 1) Endpoint “intelligent”
- `GET /api/resolve?q=<saisie>&count=<n>`
  - `q` = nom, numéro (`22010`), `stop_point:IDFM:...`, `stop_area:IDFM:...`
  - Sortie :
    - **Array de `DepartureView`** si `stop_point` ⇒ départs
    - **Objet PRIM** avec `stop_points[]` si `stop_area` ⇒ liste de quais
    - **Objet PRIM** avec `places[]` si `q` est un **nom** ou si ID introuvable ⇒ suggestions

### 2) Départs (PRIM brut et vue DTO)
- `GET /api/stop-point/{stopPointId}/departures?count=<n>` ⇒ JSON PRIM brut
- `GET /api/stop-point/{stopPointId}/departures/views?count=<n>` ⇒ **DTO `DepartureView[]`**
- `GET /api/stop-point/{stopPointId}/departures/table?count=<n>` ⇒ **tableau HTML**

### 3) Stop area (PRIM brut et vue)
- `GET /api/stop-area/{stopAreaId}/stop-points?count=<n>` ⇒ **liste des `stop_points`** (JSON PRIM)
- `GET /api/stop-area/{stopAreaId}/departures?count=<n>` ⇒ JSON PRIM brut (si implémenté)
- `GET /api/stop-area/{stopAreaId}/departures/views?count=<n>` ⇒ `DepartureView[]` (si ajouté)

### 4) Recherche
- `GET /api/places?q=<nom>&types=stop_area,stop_point` ⇒ suggestions (PRIM)

> `count` par défaut : 6–10 selon endpoint.

---

## Front Web

Le fichier `src/main/resources/static/index.html` est servi automatiquement par Spring Boot :  
→ Ouvrez `http://localhost:8080/`

Fonctions clés :
- **Saisie libre** (nom/numéro/ID) → appelle `/api/resolve`.
- Si le backend renvoie `stop_points[]`, l’UI **regroupe par nom** (ex. *Bastille*) et affiche un **accordéon** :
  - chaque `stop_point` est distingué par des **chips** : `ID 22010`, `Quai 22010`, `Métro`, `48.853, 2.369`, etc.
  - bouton **“Voir départs”** par quai ⇒ tableau des prochains départs.
- Si le backend renvoie `places[]` ⇒ UI liste des **suggestions** cliquables.

---

## Format DTO `DepartureView`

Exemple (sortie `/departures/views` ou via `/resolve` pour un stop_point) :

```json
[
  {
    "lineCode": "5",
    "lineColor": "#FF7E2E",
    "textColor": "#000000",
    "network": "RATP",
    "company": "RATP",
    "headsign": "Bobigny-Pablo-Picasso",
    "direction": "Bobigny Pablo Picasso (Bobigny)",
    "stopPointId": "stop_point:IDFM:22010",
    "stopName": "Bastille",
    "departureIso": "2025-10-11T19:33+02:00[Europe/Paris]",
    "departureHHmm": "19:33",
    "inMinutes": 4,
    "dataFreshness": "base_schedule"
  }
]
```

Champs typiques :
- `lineCode`, `lineColor`, `textColor`, `network`, `company`
- `headsign` (terminus commercial), `direction`
- `stopPointId`, `stopName`
- `departureIso`, `departureHHmm`, `inMinutes`
- `dataFreshness` (ex. `base_schedule`)

---

## Exemples d’appels

- **Départs (tableau HTML)**  
  `http://localhost:8080/api/stop-point/stop_point:IDFM:22010/departures/table?count=10`

- **Départs (DTO)**  
  `http://localhost:8080/api/stop-point/stop_point:IDFM:22010/departures/views?count=5`

- **Endpoint unifié**  
  - `http://localhost:8080/api/resolve?q=stop_point:IDFM:22010&count=6`  
  - `http://localhost:8080/api/resolve?q=stop_area:IDFM:463564`  
  - `http://localhost:8080/api/resolve?q=22010`  
  - `http://localhost:8080/api/resolve?q=Bastille`

- **Lister les quais d’une zone**  
  `http://localhost:8080/api/stop-area/stop_area:IDFM:463564/stop-points?count=200`

- **Suggestions par nom**  
  `http://localhost:8080/api/places?q=Châtelet&types=stop_area,stop_point`

---

## Dépannage (FAQ)

### `{"error":"upstream_not_found"}` ou erreur PRIM `unknown_object`
- Vérifiez le **couple endpoint ↔ type d’ID** :
  - `stop_point:IDFM:...` ⇒ utilisez `/stop-point/{id}/departures...`
  - `stop_area:IDFM:...` ⇒ `/stop-area/{id}/stop-points` ou `/stop-area/{id}/departures...`
- Utilisez `/api/resolve?q=<saisie>` : il **route** automatiquement et renvoie des **suggestions** si nécessaire.
- Essayez un ID sûr : `stop_point:IDFM:22010` (Bastille M5).

### “Doublons” Bastille
- **Normal** : une station a plusieurs **quais/directions** → plusieurs `stop_point` portant le même nom.
- L’UI **regroupe** désormais par station (Option 2) et **différencie** chaque quai par des **chips**.

### 404/502 côté backend
- 404 PRIM ⇒ `/api/resolve` renvoie des **suggestions** (places).
- 5xx PRIM ⇒ erreur amont renvoyée en **502** avec un message clair.

### Rien n’apparaît dans la page
- Ouvrez la **console** du navigateur (F12) pour voir les erreurs JS.
- Vérifiez que `index.html` est bien sous `src/main/resources/static/`.
- Assurez-vous que la **clé PRIM** est valide (et non vide).

---

## Qualité & Commit

Suivez le format **Conventional Commits** :

- `feat(ui): regroupement stop_points + chips de différenciation`
- `feat(api): endpoint /resolve (stop_point/stop_area/nom) + fallback suggestions`
- `fix(service): gestion 404 PRIM (NotFoundOnPrimException)`

---

## Évolutions possibles

- **Prévisualisation des lignes** à côté de chaque `stop_point` (appel `views?count=1` par quai).
- Ajout d’un **cache léger** (Caffeine) pour limiter la charge PRIM.
- **Paramètres avancés** (`from_datetime`, `data_freshness=real_time` si disponible).
- Internationalisation (i18n), thèmes, accessibilité (ARIA/roles).
- Tests d’intégration (MockWebServer) & CI.

---

## Licence

Ce projet est fourni **tel quel**, à adapter selon vos besoins.  
Droits d’usage des **données PRIM/Navitia** soumis aux conditions de **Île-de-France Mobilités / Navitia**.
