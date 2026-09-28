#!/usr/bin/env python3
"""
Toute table de donnees doit etre sauvegardee, ou exclue exprès.

Une table oubliee dans BackupService.TABLES ne se signale nulle part. Le
rapport de restauration ne liste que les tables PRESENTES dans la sauvegarde :
celle qui manque n'y apparait meme pas en « bloquee ». On ne s'en apercoit
qu'apres une restauration, en constatant que quelque chose a disparu — et il
est trop tard, puisque la sauvegarde ne l'avait jamais pris.

C'est arrive : monitor_extra_group, creee le 9 septembre pour porter les
groupes encadres en plus du rattachement, est restee hors de la liste pendant
douze sauvegardes. Une restauration aurait retire du mardi tous les moniteurs
qui y etaient arrives « en plus ».

Ce script compare les tables declarees par les entites JPA a celles que
BackupService reprend, et signale la difference. Les exclusions volontaires
sont ecrites ci-dessous, avec leur raison : une table absente de la liste ET
absente des exclusions est un oubli.

Usage : python3 outils/verif-sauvegarde.py
Sortie en erreur (code 1) si un oubli est trouve.
"""

import pathlib
import re
import sys

# Tables volontairement hors sauvegarde. La raison est celle du javadoc de
# BackupService ; la repeter ici evite d'exclure par habitude.
EXCLUSIONS = {
    'monitor_photo': "volumineuse, sans valeur historique",
    'student_photo': "volumineuse, sans valeur historique",
    'invitation_token': "secret a duree de vie courte",
    'password_reset_token': "secret a duree de vie courte",
    'cash_document': "les pieces justificatives doubleraient le poids de la sauvegarde",
    'backup': "les sauvegardes elles-memes ne se sauvegardent pas",
    'board_document': "les documents du CA doubleraient le poids de la sauvegarde",
}

ENTITE = re.compile(r'@Entity\b')
TABLE = re.compile(r'@Table\s*\(\s*name\s*=\s*"([a-z_0-9]+)"')
JOINTABLE = re.compile(r'@JoinTable\s*\(\s*name\s*=\s*"([a-z_0-9]+)"')
CLASSE = re.compile(r'\bclass\s+([A-Za-z0-9_]+)')


def serpent(nom):
    """MonitorAttendance -> monitor_attendance, comme la strategie par defaut."""
    return re.sub(r'(?<!^)(?=[A-Z])', '_', nom).lower()


def tables_des_entites(racine):
    """Les tables que le modele declare, explicitement ou par defaut."""
    trouvees = {}
    for fichier in sorted(racine.rglob('*.java')):
        texte = fichier.read_text(encoding='utf-8')
        if ENTITE.search(texte):
            explicite = TABLE.search(texte)
            if explicite:
                trouvees[explicite.group(1)] = fichier
            else:
                classe = CLASSE.search(texte)
                if classe:
                    trouvees[serpent(classe.group(1))] = fichier
        # Les tables de liaison n'ont pas d'entite : c'est justement celle-la
        # qu'on a oubliee.
        for liaison in JOINTABLE.finditer(texte):
            trouvees[liaison.group(1)] = fichier
    return trouvees


def tables_sauvegardees(source):
    bloc = re.search(r'static final List<String> TABLES = List\.of\((.*?)\);',
                     source.read_text(encoding='utf-8'), re.S)
    if not bloc:
        return None
    return set(re.findall(r'"([a-z_0-9]+)"', bloc.group(1)))


def main():
    racine = pathlib.Path('src/main/java/fr/clubsportif/presences')
    service = racine / 'service' / 'BackupService.java'
    if not racine.is_dir() or not service.is_file():
        print("Lancez ce script depuis la racine du projet.", file=sys.stderr)
        return 2

    sauvegardees = tables_sauvegardees(service)
    if sauvegardees is None:
        print("La liste TABLES de BackupService est introuvable : "
              "le script doit etre remis a jour.", file=sys.stderr)
        return 2

    entites = tables_des_entites(racine)
    oublis = {t: f for t, f in entites.items()
              if t not in sauvegardees and t not in EXCLUSIONS}

    # L'inverse compte aussi : une table sauvegardee qui n'existe plus fait
    # echouer la sauvegarde entiere au prochain declenchement.
    fantomes = sorted(t for t in sauvegardees
                      if t not in entites and t not in {'alert_recipient', 'system_setting'})

    if not oublis and not fantomes:
        print(f"{len(sauvegardees)} tables sauvegardees, "
              f"{len(EXCLUSIONS)} exclues volontairement. Rien d'oublie.")
        return 0

    if oublis:
        print("Tables du modele absentes de BackupService.TABLES :\n")
        for table, fichier in sorted(oublis.items()):
            print(f"  {table}")
            print(f"    declaree dans {fichier}")
            print("    -> l'ajouter a TABLES (parents avant enfants), ou "
                  "l'inscrire dans EXCLUSIONS avec sa raison.\n")

    if fantomes:
        print("Tables sauvegardees dont aucune entite ne parle :\n")
        for table in fantomes:
            print(f"  {table} -> verifier qu'elle existe encore en base.\n")

    return 1


if __name__ == '__main__':
    sys.exit(main())
