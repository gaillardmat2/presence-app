"""A lancer AVANT de supprimer ou renommer une methode publique.

    python3 outils/verif-suppression.py isComptabiliteOuverte

Pourquoi un outil pour un grep : parce que le grep evident se trompe. Une
methode `isComptabiliteOuverte` est appelee ainsi en Java, mais le gabarit
Thymeleaf ecrit `me.comptabiliteOuverte` — sans le prefixe, et avec une
minuscule. Chercher l'un ne trouve pas l'autre, et j'ai supprime une methode
sur cette base : la compilation est tombee en integration continue, deux
appels plus loin.

Le compilateur local ne peut pas rattraper ce cas. Sans Spring au classpath il
abandonne la resolution des le premier type inconnu du fichier, bien avant
d'atteindre l'appel fautif — ce qui rend ce controle textuel necessaire, et pas
seulement commode.

Ce script cherche donc les DEUX formes, dans le code comme dans les gabarits,
sans tenir compte de la casse.
"""
import re, sys, glob, os

if len(sys.argv) != 2:
    print(__doc__)
    sys.exit(2)

nom = sys.argv[1]
formes = {nom}

# La forme Thymeleaf : la propriete, sans son prefixe d'accesseur.
m = re.match(r'(get|is|set)([A-Z]\w*)$', nom)
if m:
    formes.add(m.group(2)[0].lower() + m.group(2)[1:])

trouve = 0
for chemin in sorted(glob.glob('src/**/*.java', recursive=True)
                     + glob.glob('src/**/*.html', recursive=True)):
    declaration = os.path.basename(chemin)[:-5]
    for n, ligne in enumerate(open(chemin, encoding='utf-8'), 1):
        for forme in formes:
            if re.search(r'\b' + re.escape(forme) + r'\b', ligne, re.IGNORECASE):
                print(f"{chemin}:{n}: {ligne.strip()}")
                trouve += 1
                break

print(f"\n{trouve} occurrence(s). Les formes cherchees : {', '.join(sorted(formes))}")
sys.exit(1 if trouve else 0)
