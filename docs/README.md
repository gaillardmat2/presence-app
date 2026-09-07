# Documentation

Deux documents, deux publics. Ce sont des pages HTML autonomes : ouvrez-les
directement dans un navigateur (double-clic), aucune dépendance à installer.

| Fichier | Pour qui | Contenu |
|---|---|---|
| [`guide-moniteur.html`](guide-moniteur.html) | Moniteurs, responsables, gérants de club | Activer son compte, installer l'application sur téléphone, faire l'appel, déclarer sa présence, gérer les élèves et les grades, les deux applications (présences / comptabilité), le livre des recettes et dépenses, traiter les alertes, limites du prototype |
| [`dossier-technique.html`](dossier-technique.html) | Développeur, mainteneur | Pile technique, structure du code, modèle de données, règles métier, modules, comptabilité, sécurité, variables d'environnement, envoi des e-mails, déploiement, journal des décisions, dettes |

Le [README racine](../README.md) reste le point d'entrée court : démarrage local
et mise en production.

## Ces pages sont servies par l'application

Le `pom.xml` recopie ce dossier dans `static/docs` à la compilation : les deux
documents sont donc **embarqués dans l'application** et atteignables depuis
l'icône *livre ouvert* de la barre du haut, sur `/aide`. Il n'y a qu'une seule
copie dans le dépôt — celle-ci.

Trois endroits doivent tenir ensemble, et un seul échoue bruyamment :

- `pom.xml` déclare la ressource (et redéclare `src/main/resources`, qu'une
  déclaration de ressource écrase) ;
- le `Dockerfile` copie `docs/` dans l'image de compilation — sans cette ligne,
  la production sert un lien vide **sans qu'aucune étape n'échoue** ;
- la compilation GitHub vérifie que le jar contient bien les deux pages. C'est
  cette vérification qui rend l'oubli visible.

## Mettre à jour

Ces pages décrivent le comportement réel de l'application : elles se relisent à
**chaque livraison**, au même titre que le code. Trois changements l'imposent
absolument :

- une **règle métier** qui bouge — jours des séances (`SessionCalendar`,
  `TrainingDays`), seuil d'alerte, sens d'un statut de présence
  (`AttendanceStatus`), grades, laissez-passer, rubriques comptables ;
- une **règle d'accès** qui bouge — `AccessGuard`, rôles, URL protégées ;
- une **variable d'environnement** ajoutée, renommée ou supprimée.

Mais la liste des entités, le catalogue des migrations et le journal des
décisions se démodent tout aussi vite, et plus discrètement : personne ne
remarque une table manquante dans un tableau de référence avant d'en avoir
besoin. Ils font partie de la relecture.

Les PDF sont régénérés depuis les pages HTML à chaque mise à jour ; les deux
formats ne doivent jamais raconter deux versions différentes.

Les deux pages existent aussi en version publiée sur claude.ai, partageable par
lien avec les membres du club. Quand le contenu change ici, republier là-bas :
les copies doivent rester alignées.

## Une note sur le format

Le HTML plutôt que le Markdown est un choix délibéré : ces pages sont lues par
des moniteurs bénévoles sur téléphone, avec une mise en page et une hiérarchie
typographique qui comptent. Le coût est que GitHub en affiche la source au lieu
de les rendre — ouvrez le fichier localement, ou passez par `/aide` dans
l'application.
