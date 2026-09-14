-- Trois colonnes, trois corrections distinctes.
--
-- 1. bank_transaction.details — le récit de l'opération, seconde colonne chez
--    ING (« Détails du mouvement »). Le libellé du livre devient « Libellés »
--    suivi de ce récit : la première colonne donne l'intitulé, la seconde ce
--    qui s'est réellement passé. Retenue en base pour que le rattrapage
--    « inscrire au livre » la retrouve sur un extrait déjà importé.
--
-- 2. bank_csv_mapping.col_details — la colonne du CSV qui la porte, réglable
--    à la main comme les autres. -1 : non utilisée.
--
-- 3. cash_entry.plan_line — la ligne du plan comptable choisie dans la liste.
--    Elle n'était retenue nulle part : la liste posait la rubrique et le
--    libellé puis s'oubliait, et rouvrir la fiche la montrait revenue à
--    « aucune ». On voyait un choix disparaître après l'avoir enregistré.

alter table bank_transaction
    add column if not exists details varchar(600);

alter table bank_csv_mapping
    add column if not exists col_details integer not null default -1;

alter table cash_entry
    add column if not exists plan_line varchar(160);
