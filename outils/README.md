# Contrôles avant de pousser

Deux fautes ont atteint la production sans qu'aucun outil ne les arrête. Ces
deux scripts les cherchent. Ils se lancent depuis la racine du projet :

```
python3 outils/verif-annotations.py   # sort en erreur si un problème est trouvé
python3 outils/verif-booleens.py      # liste, à relire
python3 outils/verif-suppression.py <NomDeMethode>   # avant de supprimer
```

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
