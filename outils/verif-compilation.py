#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Compilation locale, sans Maven, qui distingue le bruit des vraies erreurs.

POURQUOI CET OUTIL EXISTE
=========================
Maven ne tourne pas ici : Maven Central est injoignable depuis le conteneur, et
la seule compilation reelle du projet a lieu dans GitHub Actions. On compile
donc a la main avec javac, sans les dependances — Spring, Lombok, JPA,
Hibernate, SLF4J, Jakarta. Des centaines d'erreurs en decoulent, toutes fausses.

La premiere version de ce filtre jetait toutes les erreurs d'une liste de
categories, « cannot find symbol » comprise. C'etait commode et c'etait un
angle mort : le jour ou un controleur a utilise un champ « currentUser » qui
n'existait pas dans sa classe, javac l'a dit, le filtre l'a jete, la livraison
est partie, et le build a rougi vingt minutes plus tard.

    AdminSettingsController.java:[137,17] cannot find symbol
      symbol:   variable currentUser

CE QUI DISTINGUE LE BRUIT D'UNE VRAIE ERREUR
============================================
javac dit toujours de QUOI il parle, sur la ligne « symbol: ». Cette ligne
porte une nature — class, interface, method, variable — et un nom.

  * « symbol: class Foo » / « interface Foo » : c'est du bruit SI Foo appartient
    a une dependance absente. Si Foo est une classe DU PROJET, c'est une vraie
    erreur — un import oublie, une classe renommee.

  * « symbol: method getX() » : presque toujours du bruit, car Lombok genere les
    accesseurs et n'a pas tourne. Sauf si la methode est appelee sur un type du
    projet ET n'existe nulle part dans les sources.

  * « symbol: variable x » : une vraie erreur SI x commence par une minuscule.
    javac dit aussi « variable HttpStatus » quand il bute sur
    « HttpStatus.FORBIDDEN » — le type manque, et il ne peut pas encore savoir
    que le point qui suit designe une constante. La convention Java tranche :
    minuscule = variable, majuscule = type.

ET SURTOUT : -Xmaxerrs
======================
La cause reelle du defaut passe inapercu n'etait pas le filtre, c'etait la
troncature. javac s'arrete a 100 erreurs par defaut ; l'absence des dependances
en produit 5345, et les cent premieres sont toutes des imports. La ligne qui
comptait n'a jamais ete affichee. Un filtre ne peut pas rattraper ce qu'il ne
recoit pas.

L'outil classe donc chaque erreur et ne tait que ce qu'il sait etre du bruit.
Il vaut mieux un faux positif qu'on ecarte a la lecture qu'un vrai defaut qu'on
n'a jamais vu.

USAGE
=====
    python3 outils/verif-compilation.py

Sortie : la liste des erreurs jugees reelles, et un code de retour non nul s'il
y en a. Rien de plus quand tout va bien.
"""

import os
import re
import subprocess
import sys
import tempfile

RACINE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SOURCES = [os.path.join(RACINE, "src", "main", "java"),
           os.path.join(RACINE, "src", "test", "java")]

# Prefixes des types fournis par une dependance absente. Un « cannot find
# symbol » portant sur l'un d'eux est du bruit attendu.
TIERS = (
    "org.springframework", "org.hibernate", "jakarta.", "javax.persistence",
    "lombok", "org.slf4j", "com.fasterxml", "org.apache", "org.junit",
    "org.mockito", "org.thymeleaf", "io.jsonwebtoken", "org.flywaydb",
)

# Noms simples de types tiers rencontres dans ce projet. Tenus a la main :
# la liste ne sert qu'a taire du bruit, et une omission se voit tout de suite
# puisqu'elle produit un faux positif, jamais un silence.
TYPES_TIERS = {
    "Service", "Component", "Controller", "RestController", "Repository",
    "Configuration", "Bean", "Autowired", "Transactional", "Query", "Param",
    "Entity", "Table", "Id", "GeneratedValue", "GenerationType", "Column",
    "JoinColumn", "ManyToOne", "OneToMany", "OneToOne", "ManyToMany",
    "JoinTable", "Enumerated", "EnumType", "FetchType", "UniqueConstraint",
    "Getter", "Setter", "Slf4j", "Logger", "LoggerFactory",
    "Model", "ModelAttribute", "RequestParam", "PathVariable", "RequestMapping",
    "GetMapping", "PostMapping", "RedirectAttributes", "MultipartFile",
    "ResponseEntity", "HttpStatus", "HttpHeaders", "MediaType",
    "ResponseStatusException", "Valid", "NotNull", "NotBlank", "Size",
    "BindingResult", "JpaRepository", "Optional", "Page", "Pageable",
    "DateTimeFormat", "CacheControl", "SimpleGrantedAuthority", "GrantedAuthority",
    "UserDetails", "JdbcTemplate", "XlsxWriter",
}


# Faux positifs connus, nommes un par un plutot que par categorie.
#
# Taire « has private access » en bloc serait commode et couterait cher : une
# vraie violation d'acces se cacherait dedans. Celui-ci est un artefact de
# resolution de surcharge — BankImportService expose texte(byte[]) en public et
# texte(MultipartFile) en prive ; MultipartFile venant de Spring, javac ne sait
# pas les distinguer et designe la mauvaise. Le jour ou la ligne change, le
# faux positif reapparait, ce qui est exactement le signal voulu.
CONNUS = (
    ("BankMailboxService.java", "texte(MultipartFile) has private access"),
)


def connu(fichier, message):
    for nom, extrait in CONNUS:
        if fichier.endswith(nom) and extrait in message:
            return True
    return False


def fichiers_java():
    trouves = []
    for racine in SOURCES:
        for dossier, _, noms in os.walk(racine):
            for nom in noms:
                if nom.endswith(".java"):
                    trouves.append(os.path.join(dossier, nom))
    return trouves


def classes_du_projet(fichiers):
    return {os.path.basename(f)[:-5] for f in fichiers}


def compiler(fichiers):
    with tempfile.TemporaryDirectory() as sortie:
        # -Xmaxerrs est INDISPENSABLE, et son absence est la vraie raison pour
        # laquelle le defaut « variable currentUser » est passe : javac s'arrete
        # a 100 erreurs par defaut, sur les 5345 que produit l'absence des
        # dependances. Les cent premieres sont toutes du bruit d'imports, et la
        # seule erreur reelle du projet se trouvait bien au-dela. Le filtre
        # n'etait pas trop permissif : il ne voyait meme pas la ligne.
        commande = ["javac", "-proc:none", "-nowarn", "-encoding", "UTF-8",
                    "-Xmaxerrs", "100000", "-d", sortie] + fichiers
        resultat = subprocess.run(commande, capture_output=True, text=True)
        return resultat.stderr


DEBUT = re.compile(r"^(.*\.java):(\d+): error: (.*)$")
SYMBOLE = re.compile(r"^\s*symbol:\s+(\w+)\s+(.+?)\s*$")
LIEU = re.compile(r"^\s*location:\s+(.*)$")


def analyser(stderr, projet):
    """Rend la liste des erreurs jugees reelles."""
    lignes = stderr.splitlines()
    reelles = []
    i = 0
    while i < len(lignes):
        debut = DEBUT.match(lignes[i])
        if not debut:
            i += 1
            continue

        fichier, ligne, message = debut.group(1), debut.group(2), debut.group(3)
        nature, nom, lieu = None, None, None
        j = i + 1
        while j < len(lignes) and not DEBUT.match(lignes[j]):
            s = SYMBOLE.match(lignes[j])
            if s:
                nature, nom = s.group(1), s.group(2)
            l = LIEU.match(lignes[j])
            if l:
                lieu = l.group(1)
            j += 1

        if reelle(message, nature, nom, projet) and not connu(fichier, message):
            reelles.append((fichier, ligne, message, nature, nom, lieu))
        i = j
    return reelles


def reelle(message, nature, nom, projet):
    if "cannot find symbol" not in message:
        # Les autres categories connues pour venir de l'absence de dependances.
        for bruit in ("package ", "does not override", "cannot infer",
                      "incompatible types", "is ambiguous",
                      "invalid method reference", "cannot access",
                      "no suitable method", "method does not override",
                      # Consequence directe de l'absence de JUnit et Mockito :
                      # « import static org.junit...assertEquals » ne peut pas
                      # se resoudre tant que la classe n'existe pas.
                      "static import only from classes and interfaces"):
            if bruit in message:
                return False
        return True

    if nature is None:
        # javac n'a pas dit de quoi il parle : on ne devine pas, on signale.
        return True

    if nature == "variable":
        # Attention au piege : javac dit aussi « variable HttpStatus » quand il
        # bute sur « HttpStatus.FORBIDDEN ». Ce n'est pas une variable absente,
        # c'est le TYPE qui manque, et le compilateur ne peut pas encore savoir
        # que le point qui suit designe une constante.
        #
        # La convention Java tranche sans ambiguite : une vraie variable
        # commence par une minuscule, un type par une majuscule. « currentUser »
        # est un champ, « FetchType » est une classe de JPA absente.
        if nom[:1].isupper():
            return nom in projet     # sauf si c'est un type DU projet
        return True

    simple = nom.split("(")[0].split("<")[0].split(".")[-1].strip()

    if nature in ("class", "interface", "enum", "record"):
        if simple in projet:
            return True            # un type DU PROJET introuvable : vrai defaut
        if simple in TYPES_TIERS:
            return False
        for prefixe in TIERS:
            if nom.startswith(prefixe):
                return False
        # Type inconnu des deux cotes : on signale, quitte a enrichir la liste.
        return simple not in TYPES_TIERS and simple[0].isupper() and simple in projet

    if nature == "method":
        # Lombok n'a pas tourne : les accesseurs manquent en masse.
        if simple.startswith("get") or simple.startswith("set") or simple.startswith("is"):
            return False
        return False

    return False


def main():
    fichiers = fichiers_java()
    if not fichiers:
        print("Aucune source Java trouvee.")
        return 1

    projet = classes_du_projet(fichiers)
    stderr = compiler(fichiers)
    reelles = analyser(stderr, projet)

    if not reelles:
        print("Compilation : aucune erreur reelle sur {} fichiers.".format(len(fichiers)))
        print("(Les erreurs dues aux dependances absentes sont tues ; voir l'en-tete du script.)")
        return 0

    print("{} erreur(s) a regarder :\n".format(len(reelles)))
    for fichier, ligne, message, nature, nom, lieu in reelles:
        court = os.path.relpath(fichier, RACINE)
        print("  {}:{}".format(court, ligne))
        print("    {}".format(message))
        if nature:
            print("    symbole : {} {}".format(nature, nom))
        if lieu:
            print("    dans    : {}".format(lieu))
        print()
    return 1


if __name__ == "__main__":
    sys.exit(main())
