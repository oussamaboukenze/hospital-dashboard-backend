# ColdGuard

[![CI](https://github.com/oussamaboukenze/hospital-dashboard-backend/actions/workflows/ci.yml/badge.svg)](https://github.com/oussamaboukenze/hospital-dashboard-backend/actions/workflows/ci.yml)

Surveillance en temps réel des réfrigérateurs d'un hôpital. La plupart des vaccins se conservent entre 2 et 8 °C : ColdGuard prévient l'équipe quand un réfrigérateur sort de sa plage, ou quand il est sur le point d'en sortir.

![Suivi des alertes](docs/captures/alertes.jpg)

## Fonctionnement

```mermaid
flowchart LR
    A[Capteurs ESP32 + DHT22] -- MQTT --> B[Broker]
    B --> C[Backend Spring Boot]
    C --> D[(MySQL)]
    C -- WebSocket / STOMP --> E[Dashboard React]
```

- **Relevés** : température, humidité, batterie et état de la porte.
- **Alertes** : `WARNING` hors plage, `CRITICAL` à plus de 2 °C d'écart. Une panne ne crée qu'une alerte ouverte par réfrigérateur, pas une par relevé.
- **Anticipation** : une régression linéaire sur les 10 derniers relevés estime la tendance. Si le seuil doit être dépassé dans les 20 minutes, une alerte part avant.
- **Interventions** : un contrôleur prend l'alerte en charge, la résout et laisse une note.
- **Rôles** : l'administrateur gère les réfrigérateurs et les comptes, le contrôleur suit ceux qui lui sont affectés.
- **Carte et historique** : position des réfrigérateurs et courbes sur 24 heures, 7 ou 30 jours.

![Carte des réfrigérateurs](docs/captures/carte.jpg)

## Stack

| Partie | Technologies |
|---|---|
| Backend | Java 17, Spring Boot 3.3, Spring Data JPA, WebSocket (STOMP), Eclipse Paho |
| Base de données | MySQL |
| Frontend | React 18, TypeScript, Redux Toolkit, Recharts, Leaflet |

## Lancer le projet

Il faut Java 17, Maven, Node.js et MySQL sur le port 3306. La base `hospital_fridge_db` est créée au premier démarrage.

**Backend**, sur http://localhost:8080 :

```bash
cd backend
mvn spring-boot:run
```

Si votre MySQL a un mot de passe, utilisez le profil `mysql` avec les variables `MYSQL_USER` et `MYSQL_PASSWORD` :

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=mysql
```

**Frontend**, sur http://localhost:5173 :

```bash
cd frontend
npm install
npm run dev
```

Deux comptes de démonstration sont créés : `admin@hospital.com` / `admin123` et `controleur@hospital.com` / `tech123`. À changer hors d'un usage local.

### Envoyer un relevé

Le backend écoute `hospital/fridges/+/telemetry` sur `tcp://localhost:1883`. Les variables `MQTT_BROKER_URL`, `MQTT_USERNAME`, `MQTT_PASSWORD` et `MQTT_TOPIC` changent ces réglages. Sans broker, l'API et le dashboard restent utilisables.

```bash
mosquitto_pub -t hospital/fridges/FRIDGE-001/telemetry \
  -m '{"deviceId":"FRIDGE-001","temperature":9.4,"humidity":55,"battery":90,"doorOpen":true}'
```

À 9,4 °C, une alerte `WARNING` apparaît sur le dashboard.

## Tests

```bash
cd backend
mvn verify
```

Les tests couvrent les seuils d'alerte, le calcul de tendance, le suivi des interventions et le rejet des messages MQTT invalides. Ils tournent sans MySQL ni broker, à chaque push.

## Équipe

Projet réalisé en binôme à l'EMSI Casablanca par [Oussama Boukenze](https://github.com/oussamaboukenze) et [Zakaria Jaouhari](https://github.com/ZakariaJaouhari). Le rapport et la présentation sont dans [`Rapport & Presentation`](Rapport%20%26%20Presentation).
