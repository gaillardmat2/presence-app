#!/usr/bin/env python3
"""
Un th:if pose sur la MEME balise qu'un th:replace ne protege rien.

Thymeleaf applique ses attributs par ordre de precedence, et l'inclusion de
fragment passe AVANT la condition :

    th:insert / th:replace   100
    th:each                  200
    th:if / th:unless        300

La balise hote est donc remplacee par le fragment avant que le th:if soit lu —
et il ne sera jamais lu, puisqu'il disparait avec elle. Le fragment est inclus
quoi qu'il arrive, y compris quand la condition est fausse.

Ce n'est pas une faute visible : la page marche tant que le fragment tolere
l'absence de ses donnees. Elle tombe le jour ou il lit « student.beltLabel »
sur un ecran de creation, ou l'eleve n'existe pas encore.

Et elle tombe MAL. L'erreur survient en cours d'ecriture de la reponse, dont
l'en-tete est deja parti : le navigateur affiche le debut de la page, puis le
bloc d'erreur a l'endroit exact du fragment — avec le code 200, puisque c'est
celui qui a ete envoye. On croit a un composant casse, pas a une exception.

La forme correcte enveloppe l'inclusion dans un th:block porteur de la
condition. Le bloc ne rend aucune balise :

    <th:block th:if="${student != null}">
      <div th:replace="~{fragments/grade :: carte}"></div>
    </th:block>

Usage : python3 outils/verif-fragments.py
Sortie en erreur (code 1) si un cas est trouve.
"""

import pathlib
import re
import sys

INCLUSION = re.compile(r'th:(replace|insert|include)\s*=')
CONDITION = re.compile(r'th:(if|unless)\s*=')

# Une balise ouvrante, du « < » au « > » qui la ferme, apostrophes et
# guillemets pris en compte : un « > » dans une expression ne coupe pas.
BALISE = re.compile(r'<[A-Za-z][^>]*?>', re.DOTALL)


def balises(texte):
    """Les balises ouvrantes du fichier, avec leur numero de ligne."""
    for m in BALISE.finditer(texte):
        yield texte.count('\n', 0, m.start()) + 1, m.group(0)


def main():
    racine = pathlib.Path('src/main/resources/templates')
    if not racine.is_dir():
        print("Lancez ce script depuis la racine du projet.", file=sys.stderr)
        return 2

    fautes = []
    for fichier in sorted(racine.rglob('*.html')):
        texte = fichier.read_text(encoding='utf-8')
        for ligne, balise in balises(texte):
            if INCLUSION.search(balise) and CONDITION.search(balise):
                fautes.append((fichier, ligne, ' '.join(balise.split())))

    if not fautes:
        print("Aucune inclusion de fragment conditionnee sur sa propre balise.")
        return 0

    print("Inclusions de fragment dont la condition ne s'applique pas :\n")
    for fichier, ligne, balise in fautes:
        print(f"  {fichier}:{ligne}")
        print(f"    {balise[:160]}")
        print("    -> deplacez le th:if sur un <th:block> englobant.\n")
    return 1


if __name__ == '__main__':
    sys.exit(main())
