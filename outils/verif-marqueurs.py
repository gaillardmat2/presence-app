#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Les attributs qui servent de marqueur au JavaScript ne doivent jamais etre
poses par th:attr.

POURQUOI CET OUTIL EXISTE
=========================
Le script cherche ses points d'accroche par selecteur d'attribut :

    var plan = document.querySelector('[data-plan-ligne]');
    if (!plan) { return; }

Tant que l'attribut est ecrit en dur dans le gabarit, il est toujours la. Le
jour ou on lui fait porter une valeur :

    <select data-plan-ligne th:attr="data-plan-ligne=*{planLine}">

le comportement change du tout au tout, et en silence. Thymeleaf RETIRE un
attribut dont l'expression vaut null. Sur un mouvement pas encore classe,
planLine est vide, l'attribut disparait, le selecteur ne trouve rien et la
fonctionnalite entiere ne s'installe pas — precisement sur les fiches ou elle
devait servir. Elle ne marchait plus que la ou elle etait inutile.

Rien ne le signale : pas d'erreur, pas de 500, pas de ligne dans les journaux.
Le formulaire s'affiche normalement et ne reagit simplement plus.

LA REGLE, ET SA NUANCE
======================
Un attribut peut etre un MARQUEUR — statique, toujours present — ou porter une
VALEUR posee par th:attr, donc potentiellement absente. Quand il faut les deux,
ce sont deux attributs : « data-truc » pour le marqueur, « data-truc-choisi »
pour la valeur.

Mais la regle n'est pas absolue, et le projet en contient un contre-exemple
parfaitement legitime :

    th:attr="data-appel=${sheet.editable} ? 'eleve' : null"

Ici la disparition est VOULUE : la feuille n'est pas modifiable, le marqueur
s'efface, le script ne s'accroche pas. C'est la fonctionnalite, pas un defaut.

Aucun script ne peut distinguer « cette expression ne vaut jamais null » de
« celle-ci le vaut parfois » — il faudrait connaitre le controleur. Cet outil
ne tranche donc pas : il DRESSE LA LISTE, et chaque cas juge une fois pour
toutes est inscrit dans ACCEPTES avec sa raison. Ce qui apparait en plus est
nouveau, et demande le meme examen.

    python3 outils/verif-marqueurs.py
"""

import os
import re
import sys

RACINE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
JS = os.path.join(RACINE, "src", "main", "resources", "static", "js")
GABARITS = os.path.join(RACINE, "src", "main", "resources", "templates")

# querySelector('[data-x]'), querySelectorAll("[data-x=...]"), closest('[data-x]')
SELECTEUR = re.compile(r"""querySelector(?:All)?\(\s*['"]([^'"]+)['"]|closest\(\s*['"]([^'"]+)['"]""")
ATTRIBUT = re.compile(r"\[\s*([A-Za-z_][\w-]*)\s*[\]=~^$*|]")


def marqueurs():
    """Les attributs que le JavaScript utilise comme point d'accroche."""
    trouves = set()
    for dossier, _, noms in os.walk(JS):
        for nom in noms:
            if not nom.endswith(".js"):
                continue
            texte = open(os.path.join(dossier, nom), encoding="utf-8").read()
            for a, b in SELECTEUR.findall(texte):
                for selecteur in (a, b):
                    for attribut in ATTRIBUT.findall(selecteur or ""):
                        # Seuls les attributs de donnees servent de marqueur ;
                        # name, type, value sont des attributs de formulaire.
                        if attribut.startswith("data-"):
                            trouves.add(attribut)
    return trouves


# Cas deja examines, avec la raison. Un cas absent de cette liste est un cas
# que personne n'a encore regarde — c'est tout ce que l'outil pretend dire.
ACCEPTES = {
    ("templates/appel.html", "data-appel"):
        "disparition voulue : la feuille non modifiable n'accroche pas le script",
    ("templates/admin/reinitialisation.html", "data-mot"):
        "motDeConfirmation est toujours pose par le controleur",
    ("templates/admin/club-fermeture.html", "data-mot"):
        "le nom du club recopie ; club.name ne peut pas etre nul",
    ("templates/admin/effacement.html", "data-mot"):
        "motDeConfirmation est toujours pose par le controleur",
    ("templates/compta/doublons.html", "data-mot"):
        "l'annee est un entier, jamais null",
    ("templates/compta/banque.html", "data-mot"):
        "l'annee est un entier, jamais null",
    ("templates/compta/banque.html", "data-confirmer"):
        "litteral |...| : toujours non vide",
    ("templates/cours/catalogue.html", "data-confirmer"):
        "litteral |...| : toujours non vide",
    ("templates/cours/calendrier.html", "data-confirmer"):
        "litteral |...| : toujours non vide",
}


def accepte(chemin, attribut):
    for (fin, nom), _ in ACCEPTES.items():
        if chemin.replace("\\", "/").endswith(fin) and nom == attribut:
            return True
    return False


# th:attr="a=..., data-x=..., b=..."
TH_ATTR = re.compile(r'th:attr\s*=\s*"([^"]*)"', re.S)


def poses_par_th_attr(chemin):
    """Les attributs qu'un gabarit pose via th:attr, avec leur ligne."""
    texte = open(chemin, encoding="utf-8").read()
    resultats = []
    for correspondance in TH_ATTR.finditer(texte):
        ligne = texte.count("\n", 0, correspondance.start()) + 1
        for affectation in correspondance.group(1).split(","):
            nom = affectation.split("=")[0].strip()
            if nom:
                resultats.append((nom, ligne))
    return resultats


def main():
    attendus = marqueurs()
    if not attendus:
        print("Aucun selecteur d'attribut trouve dans le JavaScript.")
        return 0

    fautes = []
    for dossier, _, noms in os.walk(GABARITS):
        for nom in noms:
            if not nom.endswith(".html"):
                continue
            chemin = os.path.join(dossier, nom)
            for attribut, ligne in poses_par_th_attr(chemin):
                court = os.path.relpath(chemin, RACINE)
                if attribut in attendus and not accepte(court, attribut):
                    fautes.append((court, ligne, attribut))

    if not fautes:
        print("{} marqueur(s) surveille(s), {} cas deja examines, aucun nouveau."
              .format(len(attendus), len(ACCEPTES)))
        print("Marqueurs : " + ", ".join(sorted(attendus)))
        return 0

    print("{} marqueur(s) pose(s) par th:attr et pas encore examines — ils "
          "disparaitront si l'expression vaut null :\n".format(len(fautes)))
    for chemin, ligne, attribut in fautes:
        print("  {}:{}".format(chemin, ligne))
        print("    « {} » sert de point d'accroche au JavaScript.".format(attribut))
        print("    Laissez-le statique, et posez la valeur dans un attribut distinct.")
        print()
    return 1


if __name__ == "__main__":
    sys.exit(main())
