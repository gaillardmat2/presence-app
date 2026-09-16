-- La convention de volontariat, editee par moniteur et par mois.
--
-- Le club sortait ces conventions d'un classeur tenu a la main : un onglet
-- par volontaire, l'identite de l'ASBL recopiee sur chacun, les heures
-- reportees a la main depuis les feuilles d'appel. L'application connait
-- deja les heures ; il lui manquait tout le reste du document.
--
-- Trois familles de colonnes, et trois portees differentes.
--
-- 1. LE CLUB porte ce qui est vrai de l'organisation : son siege, son
--    telephone, son statut, son but, le lieu ou s'exerce l'activite, son
--    assureur. Rien de tout cela n'est ecrit en dur dans un gabarit : un
--    second club depose ses propres conventions avec ses propres donnees.
--    Le numero d'entreprise et l'IBAN existaient deja et ne sont pas
--    redemandes ici.
--
-- 2. LA PERSONNE porte son adresse postale. Elle manquait : l'application
--    n'avait besoin jusqu'ici que d'un telephone et d'une adresse
--    electronique pour joindre quelqu'un. Une convention, elle, est un
--    contrat, et un contrat nomme les deux parties par leur adresse.
--
-- 3. LE MONITEUR porte son indemnite horaire, en CENTIMES comme tous les
--    montants de cette base — un taux de 14,50 EUR ne se represente pas
--    exactement en virgule flottante, et une paie ne se discute pas a
--    l'arrondi pres. Elle vit sur la fiche du moniteur parce que c'est ce
--    que le club a demande, et elle y est reservee aux gerants de club et
--    aux administrateurs systeme : un moniteur ne fixe pas son propre taux.
--
-- Toutes ces colonnes sont facultatives. Absentes, la ligne correspondante
-- disparait simplement de la convention plutot que d'y laisser un trou —
-- meme regle que la page de garde des comptes.

alter table club add column if not exists convention_siege varchar(200);
alter table club add column if not exists convention_telephone varchar(60);
alter table club add column if not exists convention_statut varchar(120);
alter table club add column if not exists convention_but varchar(300);
alter table club add column if not exists convention_activite varchar(200);
alter table club add column if not exists convention_lieu varchar(200);
alter table club add column if not exists convention_assureur varchar(120);
alter table club add column if not exists convention_police varchar(60);

alter table person add column if not exists address varchar(250);

alter table monitor add column if not exists hourly_rate_cents integer;
