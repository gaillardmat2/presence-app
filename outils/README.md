# Contrôles avant de pousser

Chacun de ces scripts existe parce qu'une faute a atteint la production sans
qu'aucun outil ne l'arrête. Ils se lancent depuis la racine du projet :

```
python3 outils/verif-compilation.py   # LE PREMIER À LANCER — sort en erreur
python3 outils/verif-annotations.py   # sort en erreur si un problème est trouvé
python3 outils/verif-marqueurs.py     # un marqueur JS posé par th:attr
python3 outils/verif-fragments.py     # th:replace + th:if sur la même balise
python3 outils/verif-sauvegarde.py    # une table oubliée dans les sauvegardes
python3 outils/verif-thymeleaf.py     # th:with lu par th:if sur la même balise
python3 outils/verif-booleens.py      # liste, à relire
python3 outils/verif-suppression.py <NomDeMethode>   # avant de supprimer
```

## verif-compilation.py

Maven ne tourne pas ici : Maven Central est injoignable depuis le conteneur, et
la seule compilation réelle a lieu dans GitHub Actions. On compile donc à la
main avec `javac`, sans les dépendances, ce qui produit 5345 erreurs dont aucune
ne compte.

Pendant longtemps on a filtré ce bruit par catégories, « cannot find symbol »
comprise. Le jour où un contrôleur a utilisé un champ `currentUser` qui
n'existait pas dans sa classe, `javac` l'a dit, le filtre l'a jeté, la livraison
est partie, et le build a rougi vingt minutes plus tard.

La cause n'était d'ailleurs pas le filtre mais **la troncature** : `javac`
s'arrête à 100 erreurs par défaut, et les cent premières sont toutes des
imports. La ligne qui comptait n'a jamais été affichée. D'où `-Xmaxerrs`, sans
quoi aucun filtre ne peut rien rattraper.

Le script classe ensuite chaque erreur sur ce que `javac` dit du symbole. La
règle utile : `symbol: variable x` est une vraie erreur quand `x` commence par
une minuscule — `currentUser` est un champ, `HttpStatus` est un type de Spring
que `javac` annonce aussi comme « variable » parce qu'il bute sur
`HttpStatus.FORBIDDEN`. Les faux positifs restants sont nommés un par un dans
`CONNUS`, avec leur raison, plutôt que tus par catégorie.

## verif-marqueurs.py

Le JavaScript s'accroche aux gabarits par sélecteur d'attribut :
`document.querySelector('[data-plan-ligne]')`. Tant que l'attribut est écrit en
dur, il est toujours là. Le jour où on lui fait porter une valeur —
`th:attr="data-plan-ligne=*{planLine}"` — tout change en silence : **Thymeleaf
retire un attribut dont l'expression vaut `null`**. Sur un mouvement pas encore
classé, `planLine` est vide, l'attribut disparaît, et la fonctionnalité entière
ne s'installe pas — précisément sur les fiches où elle devait servir. Elle ne
marchait plus que là où elle était inutile, sans erreur ni ligne de journal.

La règle : un attribut est soit un **marqueur** statique, soit une **valeur**
posée par `th:attr`. Jamais les deux. Quand il faut les deux, ce sont deux
attributs.

Elle n'est pas absolue — `data-appel=${sheet.editable} ? 'eleve' : null` fait
disparaître le marqueur *exprès*, et c'est la fonctionnalité. Aucun script ne
peut trancher sans connaître le contrôleur : celui-ci dresse donc la liste, et
chaque cas jugé une fois est inscrit dans `ACCEPTES` avec sa raison. Ce qui
apparaît en plus n'a pas encore été regardé.

## verif-annotations.py

Une annotation posée deux fois devant la même déclaration ne compile pas —
`@Transactional` n'est pas répétable. Un `javac` lancé sans Spring au classpath
déclare l'annotation *introuvable* bien avant de remarquer qu'elle est répétée :
le message qui compte est masqué par celui qui ne compte pas. Ce script lit donc
le texte des fichiers. Il ignore les annotations de paramètre, qui se répètent
légitimement, une par paramètre.

## verif-booleens.py

Thymeleaf tolère un attribut de modèle absent tant qu'on le teste seul :
`th:if="${x}"` sur `null` vaut « faux ». Dès que le nom entre dans une opération
— `and`, `or`, `!`, une comparaison — SpEL doit convertir `null` en booléen, ne
sait pas le faire, et la page tombe en 500.

Le script liste, gabarit par gabarit, les noms qui apparaissent dans une
opération. Ce sont ceux-là, et eux seuls, qui exigent un attribut **toujours**
posé — y compris dans la branche du `if` où il vaut « faux ». La liste se relit,
elle ne se valide pas toute seule : le script ne sait pas quel contrôleur rend
quel gabarit.

## verif-suppression.py

À lancer **avant** de supprimer ou renommer une méthode publique, avec son nom :

```
python3 outils/verif-suppression.py isComptabiliteOuverte
```

Pourquoi un outil pour un grep : parce que le grep évident se trompe. Une
méthode `isComptabiliteOuverte` s'appelle ainsi en Java, mais le gabarit
Thymeleaf écrit `me.comptabiliteOuverte` — sans le préfixe, et avec une
minuscule. Chercher l'une ne trouve pas l'autre. Une méthode a été supprimée sur
cette base, et la compilation est tombée en intégration continue, deux appels
plus loin.

Le compilateur local ne rattrape pas ce cas : sans Spring au classpath, `javac`
abandonne la résolution dès le premier type inconnu du fichier, bien avant
d'atteindre l'appel fautif. Le contrôle textuel n'est donc pas une commodité,
c'est le seul filet disponible ici.

## verif-fragments.py

```
python3 outils/verif-fragments.py   # sort en erreur si un cas est trouvé
```

Un `th:if` posé sur la **même balise** qu'un `th:replace` ne protège rien.
Thymeleaf applique ses attributs par précédence, et l'inclusion de fragment
passe avant la condition : `th:insert`/`th:replace` valent 100, `th:each` 200,
`th:if`/`th:unless` 300. La balise hôte est donc remplacée par le fragment
**avant** que la condition soit lue — et elle ne le sera jamais, puisqu'elle
disparaît avec la balise. Le fragment est inclus quoi qu'il arrive.

La faute est invisible tant que le fragment tolère l'absence de ses données.
Elle est tombée le jour où la carte du grade, incluse sur l'écran de *création*
d'un élève, a lu `student.beltLabel` sur un élève qui n'existait pas encore.

Et elle tombe mal. L'erreur survient en cours d'écriture de la réponse,
l'en-tête déjà parti : le navigateur affiche le début de la page normalement,
puis le bloc d'erreur à l'endroit exact du fragment, portant le code **200** —
celui qui a été envoyé avant que quoi que ce soit n'échoue. On croit à un
composant cassé, pas à une exception, et on cherche la panne au mauvais endroit.

La forme correcte enveloppe l'inclusion dans un `th:block`, qui ne rend aucune
balise :

```html
<th:block th:if="${student != null}">
  <div th:replace="~{fragments/grade :: carte}"></div>
</th:block>
```

## verif-sauvegarde.py

```
python3 outils/verif-sauvegarde.py   # sort en erreur si une table est oubliée
```

Une table oubliée dans `BackupService.TABLES` ne se signale **nulle part**. Le
rapport de restauration ne liste que les tables présentes dans la sauvegarde :
celle qui manque n'y apparaît même pas en « bloquée ». On ne s'en aperçoit
qu'après une restauration, en constatant qu'une chose a disparu — et il est
alors trop tard, puisque la sauvegarde ne l'avait jamais prise.

C'est arrivé. `monitor_extra_group`, créée le 9 septembre pour porter les
groupes encadrés en plus du rattachement, est restée hors de la liste pendant
douze sauvegardes ; une restauration aurait retiré du mardi tous les moniteurs
qui y étaient arrivés « en plus ». La table de liaison est le cas le plus
exposé : elle n'a pas de classe d'entité à elle, donc rien qui attire l'œil.

Le script compare les tables déclarées par les entités — `@Table`, `@JoinTable`,
et le nom par défaut d'une entité qui n'en déclare pas — à celles que
`BackupService` reprend. Les exclusions volontaires (photos, jetons, pièces
justificatives, sauvegardes elles-mêmes) sont écrites dans le script **avec leur
raison** : une table absente de la liste et absente des exclusions est un oubli,
pas un choix.


## verif-thymeleaf.py

```
python3 outils/verif-thymeleaf.py   # sort en erreur si un cas est trouvé
```

Thymeleaf applique ses attributs par **précédence**, pas dans l'ordre où ils
sont écrits. `th:if` vaut 300, `th:with` vaut 600 : sur une même balise, la
condition s'évalue donc **avant** que la variable n'existe.

```html
<!-- faux : « horaire » vaut null au moment du th:if -->
<span th:with="horaire=${groupe.horaireLabelDe(date.dayOfWeek)}"
      th:if="${!horaire.isEmpty()}" th:text="${horaire}"></span>

<!-- juste : th:with monte d'un cran -->
<th:block th:with="horaire=${groupe.horaireLabelDe(date.dayOfWeek)}">
  <span th:if="${!horaire.isEmpty()}" th:text="${horaire}"></span>
</th:block>
```

Ce qui rend le défaut coûteux, c'est le moment où il se produit. L'erreur
survient pendant l'**écriture** de la page, alors que l'en-tête `200 OK` est
déjà parti au navigateur. Le serveur ne peut plus le corriger en 500 : il
bascule sur la page d'erreur, qui lit un statut resté à 200. L'utilisateur voit
« erreur 200 » — un code de succès sur un écran d'erreur — et rien dans ce
message ne désigne la balise fautive.

C'est arrivé le 17 septembre sur la feuille d'appel, et la même ligne avait été
recopiée sur la fiche de cours : deux écrans morts, un message qui ne voulait
rien dire. Le script lit chaque balise ouvrante des gabarits et signale une
variable déclarée par `th:with` puis citée par `th:if`, `th:unless`, `th:each`,
`th:switch`, `th:case` ou `th:object` — les six attributs dont la précédence est
inférieure à 600. Les attributs de rendu (`th:text`, `th:href`, `th:value`…)
s'appliquent après, eux ne posent pas de problème.
