"""Noms lus dans une OPERATION, ou null ne pardonne pas.

Thymeleaf tolere un attribut absent tant qu'on le teste seul : th:if="${x}"
sur null vaut « faux ». Des que le nom entre dans une operation — and, or, !,
une comparaison — SpEL doit convertir null en booleen ou en nombre, et la page
tombe en 500. Ce sont donc ces expressions-la, et elles seules, qui exigent un
attribut toujours pose.
"""
import re, glob, os

RACINE = 'src/main/resources/templates'
CHAINE = re.compile(r"'[^']*'")
MOTS = {'and', 'or', 'not', 'null', 'true', 'false', 'gt', 'lt', 'ge', 'le',
        'eq', 'ne', 'div', 'mod', 'new', 'instanceof', 'T', 'size', 'isEmpty'}
OPERATEUR = re.compile(r'(?:\band\b|\bor\b|\bnot\b|!|>=|<=|==|!=|>|<|\+|-|\bgt\b|\blt\b)')

for chemin in sorted(glob.glob(RACINE + '/**/*.html', recursive=True)):
    nom = os.path.relpath(chemin, RACINE)[:-5].replace(os.sep, '/')
    texte = open(chemin, encoding='utf-8').read()

    locaux = set()
    for each in re.findall(r'th:each="([^"]*)"', texte):
        locaux |= {v.strip() for v in each.split(':')[0].split(',') if v.strip()}
    for avec in re.findall(r'th:with="([^"]*)"', texte):
        locaux |= set(re.findall(r'(\w+)\s*=', avec))
    for frag in re.findall(r'th:fragment="[\w\-]+\(([^)]*)\)"', texte):
        locaux |= {v.strip() for v in frag.split(',') if v.strip()}

    trouves = set()
    for expr in re.findall(r'\$\{([^}]*)\}', texte):
        propre = CHAINE.sub(' ', expr)
        if not OPERATEUR.search(propre):
            continue
        for n in re.findall(r"(?<![\w.#])([a-zA-Z_]\w*)", propre):
            if n not in MOTS and n not in locaux:
                trouves.add(n)
    if trouves:
        print(f"{nom}: {', '.join(sorted(trouves))}")
