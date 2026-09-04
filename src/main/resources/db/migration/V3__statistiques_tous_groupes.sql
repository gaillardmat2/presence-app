-- Designation permettant a un moniteur de consulter les statistiques de tous
-- les groupes de son club, sans lui accorder les droits d'administration.
--
-- Les administrateurs y ont acces par leur role : cette colonne ne concerne que
-- les moniteurs ordinaires expressement designes.

alter table monitor add column stats_all_groups boolean not null default false;
