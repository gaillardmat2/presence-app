-- Le numero d'entreprise (BCE) du club : une variable de sa fiche, reprise
-- telle quelle sur la page de garde des comptes imprimes et exportes.
--
-- Facultatif : un club qui ne l'a pas encore renseigne voit simplement la
-- ligne disparaitre de la page de garde, plutot qu'un champ vide.

alter table club add column if not exists numero_entreprise varchar(20);
