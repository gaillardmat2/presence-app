"""Detecte deux fois la meme annotation devant une meme declaration.

javac local ne peut pas le voir : sans Spring au classpath l'annotation est
« cannot find symbol » bien avant d'etre « not a repeatable annotation ».

Les annotations de PARAMETRE ne comptent pas : elles se repetent legitimement,
une par parametre. On ne regarde donc que celles posees hors parentheses.
"""
import re, sys, glob


def profondeur(ligne, depart):
    """Balance des parentheses, en sautant chaines, caracteres et commentaires."""
    d = depart
    i = 0
    while i < len(ligne):
        c = ligne[i]
        if c == '"':
            i += 1
            while i < len(ligne):
                if ligne[i] == '\\':
                    i += 2
                    continue
                if ligne[i] == '"':
                    break
                i += 1
        elif c == "'":
            i += 1
            while i < len(ligne):
                if ligne[i] == '\\':
                    i += 2
                    continue
                if ligne[i] == "'":
                    break
                i += 1
        elif c == '/' and i + 1 < len(ligne) and ligne[i + 1] == '/':
            break
        elif c == '(':
            d += 1
        elif c == ')':
            d -= 1
        i += 1
    return d


probleme = 0
for chemin in sorted(glob.glob('src/**/*.java', recursive=True)):
    vues = {}
    d = 0
    bloc = False           # dans un commentaire /* */
    for n, ligne in enumerate(open(chemin, encoding='utf-8'), 1):
        nu = ligne.strip()
        avant = d
        if bloc:
            if '*/' in nu:
                bloc = False
            continue
        if nu.startswith('/*'):
            if '*/' not in nu:
                bloc = True
            continue
        if not nu or nu.startswith('//') or nu.startswith('*'):
            continue
        m = re.match(r'@([A-Za-z_][\w.]*)', nu)
        if m and avant == 0:
            nom = m.group(1)
            if nom in vues:
                print(f"{chemin}:{n}: @{nom} deja pose ligne {vues[nom]}")
                probleme = 1
            else:
                vues[nom] = n
        elif not m:
            vues = {}
        d = profondeur(ligne, d)
    if d != 0:
        print(f"{chemin}: parentheses desequilibrees ({d}) — verification approximative")

sys.exit(probleme)
