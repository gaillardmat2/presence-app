# Présences — gestion des présences d'un club sportif

Application web Spring Boot, installable sur téléphone (PWA), pour relever les
présences des élèves et des moniteurs, club par club et groupe par groupe.

**Documentation** — dans [`docs/`](docs/), à ouvrir dans un navigateur :

- [Guide du moniteur](docs/guide-moniteur.html) — prise en main pour les moniteurs
  et administrateurs du club.
- [Dossier technique](docs/dossier-technique.html) — architecture, règles métier,
  variables d'environnement, déploiement et pièges d'hébergement.

---

## Ce que fait l'application

| Règle demandée | Où c'est implémenté |
|---|---|
| Multi-clubs, chaque club a des groupes, chaque groupe des élèves et des moniteurs | `domain/Club`, `TrainingGroup`, `Monitor`, `Student` |
| Un moniteur ajoute et modifie des élèves **de son seul groupe** | `web/StudentController` + `security/AccessGuard.requireOwnGroup` |
| Un moniteur pointe élèves **et** moniteurs de son groupe | `web/AttendanceController`, `service/AttendanceService` |
| Un moniteur déclare à l'avance ses propres présences | `web/AvailabilityController` → `/ma-presence` |
| Chaque groupe a un moniteur responsable qui reçoit alertes et pop-up | `TrainingGroup.responsibleMonitor`, `service/AlertService` |
| Pop-up avec les coordonnées de contact, ou demande de complétion si elles manquent | `templates/fragments/layout.html` fragment `popup` + `Student.isContactComplete()` |
| Alerte après N séances sans présence (N réglable par le sysadmin, 3 par défaut) | `AlertService.evaluateStudent`, `SettingsService.absenceThreshold` |
| E-mail aux personnes définies dans l'admin | `domain/AlertRecipient`, `MailService.sendRepeatedAbsenceAlert` |
| Chaque moniteur ne voit que sa partie de l'application | `security/AccessGuard`, `config/SecurityConfig` |
| Interface d'administration avec les 4 opérations CRUD | `web/admin/*`, `/admin/**` |
| Un moniteur appartient à plusieurs clubs, un seul groupe par club | `ClubMembership` (unique par moniteur × club) + `MonitorService.applyMembership` |
| Menu déroulant des moniteurs encore assignables comme administrateurs | `/admin/administrateurs`, `MonitorService.assignableAdmins` |
| Seuls les moniteurs se connectent, via un lien d'inscription envoyé par l'admin | `AccountService.invite`, `/inscription/{token}` |
| Mot de passe oublié | `/mot-de-passe-oublie`, `/reinitialisation/{token}` |
| Les cours ont lieu le dimanche, le mardi et/ou le samedi | `domain/TrainingDays` pour la règle, `service/SessionCalendar` — **le seul endroit qui répond aux questions de date**, toujours à partir d'un groupe |
| Un élève vient le dimanche *ou* en semaine, jamais les deux | `TrainingDays.isValidForStudent`, vérifié dans `StudentService` |
| Temps presté par un moniteur sur une séance | `MonitorAttendance.minutes`, droit par `AccessGuard.canRecordDuration` |
| Export CSV, sauvegardes, restauration, effacement, remise à zéro | `/admin/systeme/**`, `BackupService` `RestoreService` `DeletionService` |
| Classeurs Excel dont les totaux, taux et montants sont des formules (corriger une cellule met tout à jour) | `service/XlsxWriter` + chaque `*ExportService` — voir le dossier technique, « Les classeurs Excel calculent eux-mêmes » |
| Un seul menu, rangé par rubriques, qui ne montre que ce que chacun peut ouvrir — colonne sur grand écran, panneau + barre du bas sur téléphone, jamais deux fois la même page à l'écran | `web/Navigation.java` (contenu), fragment `topbar` de `layout.html` et `accueil.html` (affichage) |
| Toute erreur ouvre une fenêtre qui explique, et la fermer ramène à la page précédente | `web/GlobalErrorAdvice.toutLeReste`, `static/js/erreur.js`, fragment `head` de `layout.html` |

Trois rôles : `MONITOR` (son groupe), `CLUB_ADMIN` (tout son club, via l'admin),
`SYSADMIN` (tous les clubs et les paramètres système).

---

## Démarrer en local

Prérequis : **JDK 21** et **Maven 3.9+** (ou IntelliJ IDEA, qui embarque Maven).

```bash
mvn spring-boot:run
```

Puis ouvrir <http://localhost:8080>.

Le profil `dev` est actif par défaut : base **H2** dans `./data/`, jeu de
démonstration créé au premier lancement, **aucun e-mail réellement envoyé**
(les messages sont écrits dans les logs, cherchez `[MAIL SIMULE]`).

Comptes de démonstration, mot de passe `ChangezMoi2026!` :

| E-mail | Rôle |
|---|---|
| `admin@exemple.fr` | administrateur système |
| `sarah@exemple.fr` | administratrice du club |
| `karim@exemple.fr` | moniteur, responsable du groupe Dauphins 3 |
| `thomas@exemple.fr` | moniteur |

Le jeu de démonstration contient trois séances validées où **Amir Kessai** est
absent et sans coordonnées : connectez-vous en `karim@exemple.fr` puis lancez
*Administration → Système → Recalculer les alertes* pour voir la pop-up de
demande de coordonnées.

Console H2 : <http://localhost:8080/h2> (JDBC `jdbc:h2:file:./data/presences`,
utilisateur `sa`, mot de passe vide).

---

## Mise en production (Render + Brevo)

Le profil `prod` utilise PostgreSQL, Flyway pour le schéma, et l'API HTTPS de Brevo
pour les e-mails.

```bash
export SPRING_PROFILES_ACTIVE=prod
export DB_HOST="<hôte>"
export DB_PORT=5432
export DB_NAME="<base>"
export DB_USER="…"
export DB_PASSWORD="…"
export MAIL_ENABLED=true
export BREVO_API_KEY="…"                      # clé d'API v3, onglet "API Keys"
export MAIL_FROM="presences@votre-club.fr"    # expéditeur VÉRIFIÉ chez Brevo
export APP_BASE_URL="https://presences.votre-club.fr"

mvn clean package
java -jar target/presences-0.1.0.jar
```

> **Pourquoi l'API et pas le SMTP.** Render bloque le trafic sortant vers les ports
> SMTP 25, 465 et 587 sur ses services gratuits. Le symptôme est un
> `ConnectException: Operation timed out`, et il touche tous les fournisseurs, Gmail
> compris. `MailService` conserve une voie SMTP (`MAIL_HOST`, `MAIL_PORT`,
> `MAIL_USER`, `MAIL_PASSWORD`) utilisée seulement si `BREVO_API_KEY` est vide.
>
> Côté Brevo, deux réglages bloquent l'envoi s'ils sont mal posés : l'adresse
> `MAIL_FROM` doit être un expéditeur vérifié, et le blocage par IP des clés d'API
> (Sécurité → IPs autorisées) doit être désactivé ou couvrir les plages de sortie
> de l'hébergeur.

`APP_BASE_URL` sert à construire les liens d'inscription et de
réinitialisation : s'il est faux, les liens reçus par e-mail ne fonctionneront pas.

Au tout premier démarrage sur une base vide, un compte administrateur système
est créé et **son mot de passe est écrit dans les logs**. Changez-le
immédiatement. Vous pouvez le fixer à l'avance :

```bash
export PRESENCES_BOOTSTRAP_EMAIL="vous@votre-club.fr"
export PRESENCES_BOOTSTRAP_PASSWORD="…"
```

---

## Application sur téléphone

Il n'y a pas d'application à installer depuis un store : c'est une PWA.
Sur Android (Chrome) comme sur iOS (Safari), ouvrir le site puis
« Ajouter à l'écran d'accueil ». L'application s'ouvre alors en plein écran,
avec son icône. Un service worker garde les pages consultées et affiche une
page dédiée en cas de coupure réseau.

---

## Structure

```
domain/       entités JPA
repository/   accès aux données (Spring Data)
service/      règles métier — AttendanceService, AlertService, AccountService…
security/     authentification et règles d'accès (AccessGuard)
web/          contrôleurs moniteur
web/admin/    contrôleurs d'administration
resources/templates/  gabarits Thymeleaf
resources/static/     CSS, JS, manifeste PWA, service worker
resources/db/migration/  schéma Flyway (production)
```

En développement le schéma est généré par Hibernate (`ddl-auto: update`) ;
en production il vient de `V1__schema.sql` et Hibernate se contente de le
valider. **Toute modification d'entité doit donc s'accompagner d'une nouvelle
migration `V2__…sql`.**

---

## Points ouverts, assumés

- Un groupe n'a qu'un seul horaire, commun à tous ses jours d'entraînement.
- Un appel validé se rouvre par un administrateur ou le moniteur responsable du
  groupe ; un administrateur système peut corriger une ligne sans rouvrir.
- Les sauvegardes vivent dans la base qu'elles protègent : contre un effacement
  accidentel elles fonctionnent, contre la perte de la base non. La copie par
  e-mail reste à faire.
- Un retard compte comme une présence dans le calcul des absences répétées ;
  une absence excusée compte comme une absence. Voir `AttendanceStatus`.
- Les notifications sont in-app (cloche + pop-up) et par e-mail. Pas de push
  navigateur pour l'instant.
