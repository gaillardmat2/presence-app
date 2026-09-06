# Documentation

Deux documents, deux publics. Ce sont des pages HTML autonomes : ouvrez-les
directement dans un navigateur (double-clic), aucune dépendance à installer.

| Fichier | Pour qui | Contenu |
|---|---|---|
| [`guide-moniteur.html`](guide-moniteur.html) | Moniteurs et administrateurs du club | Activer son compte, installer l'application sur téléphone, faire l'appel, déclarer sa présence, gérer les élèves, traiter les alertes, limites du prototype |
| [`dossier-technique.html`](dossier-technique.html) | Développeur, mainteneur | Pile technique, structure du code, modèle de données, règles métier, sécurité, variables d'environnement, envoi des e-mails, déploiement, journal des décisions, dettes |

Le [README racine](../README.md) reste le point d'entrée court : démarrage local
et mise en production.

## Mettre à jour

Ces pages décrivent le comportement réel de l'application. Trois changements
imposent de les relire :

- une **règle métier** qui bouge — jours des séances (`SessionCalendar`, `TrainingDays`), seuil
  d'alerte, sens d'un statut de présence (`AttendanceStatus`) ;
- une **règle d'accès** qui bouge — `AccessGuard`, rôles, URL protégées ;
- une **variable d'environnement** ajoutée, renommée ou supprimée.

Les deux pages existent aussi en version publiée sur claude.ai, partageable par
lien avec les membres du club. Quand le contenu change ici, republier là-bas :
les deux copies doivent rester alignées.

## Une note sur le format

Le HTML plutôt que le Markdown est un choix délibéré : ces pages sont lues par
des moniteurs bénévoles sur téléphone, avec une mise en page et une hiérarchie
typographique qui comptent. Le coût est que GitHub en affiche la source au lieu
de les rendre — ouvrez le fichier localement, ou passez par le lien publié.
