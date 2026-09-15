-- Personnalisation de la page de garde des comptes (impression et export).
--
-- Le club a demande de pouvoir editer directement, depuis l'ecran Comptes,
-- l'intitule affiche, une ligne d'adresse, le titre du document et une
-- mention libre — sans passer par la fiche du club, qui reste reservee au
-- numero d'entreprise : une donnee d'identification de l'association, pas
-- un reglage de mise en forme d'un document en particulier.
--
-- Les quatre colonnes sont facultatives : vides, la page de garde retombe
-- sur son comportement actuel (nom du club, titre "Comptes").

alter table club add column if not exists comptes_intitule varchar(150);
alter table club add column if not exists comptes_adresse varchar(200);
alter table club add column if not exists comptes_titre varchar(60);
alter table club add column if not exists comptes_mention_libre varchar(500);
