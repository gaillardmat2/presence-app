-- Temps preste par un moniteur aupres de son groupe, sur une seance.
--
-- En minutes, et non en heures decimales : une seance dure une heure et demie
-- ou deux heures quinze, et personne n'a envie de saisir « 2,25 ». La colonne
-- reste nulle tant que rien n'a ete encode — l'absence d'information se
-- distingue ainsi d'un temps nul, qui voudrait dire « venu pour rien ».
alter table monitor_attendance add column minutes integer;
