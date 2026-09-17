#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Thymeleaf applique ses attributs par PRECEDENCE, pas dans l'ordre ou ils sont
ecrits sur la balise.

POURQUOI CET OUTIL EXISTE
=========================
Une ligne comme celle-ci parait evidente, et elle est fausse :

    <span th:with="horaire=${groupe.horaireLabelDe(date.dayOfWeek)}"
          th:if="${!horaire.isEmpty()}" th:text="${horaire}"></span>

th:if vaut 300, th:with vaut 600. La condition s'evalue donc AVANT que la
variable n'existe : « horaire » y vaut null, et .isEmpty() part en erreur.

Ce qui rend le defaut penible, c'est le moment ou il se produit. L'erreur
survient pendant l'ECRITURE de la page, alors que l'en-tete « 200 OK » est deja
parti au navigateur. Le serveur ne peut plus le corriger en 500 : il bascule sur
la page d'erreur, qui lit un statut reste a 200. L'utilisateur voit donc
« erreur 200 » — un code de succes sur un ecran d'erreur — et rien dans ce
message ne designe la balise fautive.

C'est arrive une fois, sur la feuille d'appel, et la meme ligne avait ete
recopiee sur la fiche de cours. D'ou ce script.

LA REGLE
========
Sur une meme balise, une variable posee par th:with ne peut pas etre lue par
th:if, th:unless, th:each, th:switch ni th:case. Elle est en revanche lisible
par th:text, th:value, th:href, th:attr et les autres attributs de rendu, dont
la precedence est plus basse (1000 et au-dela).

Quand il faut les deux, th:with monte d'un cran :

    <th:block th:with="horaire=${...}">
        <span th:if="${!horaire.isEmpty()}" th:text="${horaire}"></span>
    </th:block>

CE QUE LE SCRIPT NE VOIT PAS
============================
Il travaille sur le texte, balise par balise, sans analyser les expressions en
profondeur : il signale une variable de th:with citee dans un attribut de
precedence superieure sur la MEME balise. Une variable homonyme venue d'un
th:with englobant produirait donc une fausse alerte — cas assez tordu pour
qu'on prefere l'alerte au silence.

Les precedences sont celles de Thymeleaf 3 :
    th:insert/th:replace 100, th:each 200, th:if/th:unless/th:switch/th:case 300,
    th:object 400, th:with 600, th:attr 700, th:value/th:href/... 1000+,
    th:text/th:utext 1200.
"""

import pathlib
import re
import sys

GABARITS = pathlib.Path("src/main/resources/templates")

# Les attributs qui s'appliquent AVANT th:with (precedence < 600).
AVANT_WITH = ["th:if", "th:unless", "th:each", "th:switch", "th:case", "th:object"]

# Une balise ouvrante, avec ses attributs. Suffisant ici : les gabarits du
# projet ne contiennent pas de « > » dans une valeur d'attribut.
BALISE = re.compile(r"<[a-zA-Z][^>]*>", re.DOTALL)

# th:with="a=${...}, b=${...}" — on ne retient que les noms declares.
DECLARATION = re.compile(r"""th:with\s*=\s*["']([^"']*)["']""", re.DOTALL)


def variables(balise):
    """Les noms de variables declares par le th:with de cette balise."""
    trouve = DECLARATION.search(balise)
    if not trouve:
        return []
    noms = []
    for morceau in trouve.group(1).split(","):
        if "=" in morceau:
            nom = morceau.split("=", 1)[0].strip()
            if nom:
                noms.append(nom)
    return noms


def attribut(balise, nom):
    """La valeur d'un attribut de cette balise, ou None."""
    trouve = re.search(nom.replace(":", r"\:") + r"""\s*=\s*["']([^"']*)["']""",
                       balise, re.DOTALL)
    return trouve.group(1) if trouve else None


def analyser(chemin):
    """Les defauts d'un gabarit : (ligne, attribut, variable, extrait)."""
    texte = chemin.read_text(encoding="utf-8")
    defauts = []
    for balise in BALISE.finditer(texte):
        brut = balise.group(0)
        noms = variables(brut)
        if not noms:
            continue
        for nom_attribut in AVANT_WITH:
            valeur = attribut(brut, nom_attribut)
            if valeur is None:
                continue
            for nom in noms:
                # Le nom cite comme variable : precede de $ { ou d'un espace,
                # et suivi d'autre chose qu'une lettre. « horaires » ne doit pas
                # declencher sur « horaire ».
                if re.search(r"(?<![\w.])" + re.escape(nom) + r"(?![\w])", valeur):
                    ligne = texte.count("\n", 0, balise.start()) + 1
                    defauts.append((ligne, nom_attribut, nom, brut.strip()[:110]))
    return defauts


def main():
    racine = pathlib.Path.cwd()
    if not (racine / GABARITS).exists():
        print("A lancer depuis la racine du projet.", file=sys.stderr)
        return 2

    total = 0
    fichiers = 0
    for chemin in sorted((racine / GABARITS).rglob("*.html")):
        defauts = analyser(chemin)
        if not defauts:
            continue
        fichiers += 1
        for ligne, nom_attribut, nom, extrait in defauts:
            if total == 0:
                print("Variable de th:with lue par un attribut qui s'applique AVANT lui :\n")
            total += 1
            relatif = chemin.relative_to(racine)
            print("  {}:{}".format(relatif, ligne))
            print("    « {} » est declaree par th:with (600) et lue par {} ({}).".format(
                nom, nom_attribut, precedence(nom_attribut)))
            print("    Au moment ou la condition s'evalue, la variable n'existe pas encore.")
            print("    {}".format(extrait))
            print("    -> deplacer th:with sur un <th:block> englobant.\n")

    if total == 0:
        compte = len(list((racine / GABARITS).rglob("*.html")))
        print("{} gabarits verifies, aucune variable de th:with lue trop tot.".format(compte))
        return 0

    print("{} defaut(s) dans {} fichier(s).".format(total, fichiers))
    print("Rappel : l'erreur survient au rendu, donc la page d'erreur affiche 200.")
    return 1


def precedence(nom_attribut):
    return {
        "th:insert": 100, "th:replace": 100,
        "th:each": 200,
        "th:if": 300, "th:unless": 300, "th:switch": 300, "th:case": 300,
        "th:object": 400,
    }.get(nom_attribut, "?")


if __name__ == "__main__":
    sys.exit(main())
