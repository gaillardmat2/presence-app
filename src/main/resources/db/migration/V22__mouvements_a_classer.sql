-- Les mouvements inscrits automatiquement depuis la banque.
--
-- Un extrait importe alimente desormais le livre : chaque ligne bancaire y
-- entre comme un mouvement, et le rapprochement se fait dans la foulee. C'est
-- ce que la pratique attend d'un logiciel comptable, et ce qui evite de
-- ressaisir a la main ce que la banque a deja ecrit.
--
-- Reste ce que la banque ne sait pas : la RUBRIQUE du modele legal, le libelle
-- lisible, la piece justificative. Une ligne inscrite automatiquement arrive
-- donc avec la rubrique « Autres » et ce drapeau leve. Il ne s'agit pas d'un
-- detail cosmetique : c'est lui qui empeche de deposer au greffe un etat dont
-- la moitie des montants sont en « Autres » sans que personne l'ait vu.
--
-- Il retombe des qu'un humain enregistre la fiche du mouvement — c'est-a-dire
-- des qu'il a lu la rubrique proposee et l'a gardee ou changee.

alter table cash_entry add column to_classify boolean not null default false;
