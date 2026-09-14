-- La colonne « Pièce » du livre, alimentée depuis le fichier de la banque.
--
-- Deux ajouts, et rien d'autre :
--   * bank_transaction.document_ref retient la référence lue dans le fichier,
--     pour que le rattrapage « inscrire au livre » la retrouve sur un extrait
--     déjà importé ;
--   * bank_csv_mapping.col_document dit QUELLE colonne du CSV la porte. Valeur
--     par défaut -1 : « non utilisée », ce qui laisse les réglages existants se
--     comporter exactement comme avant.
--
-- Les deux instructions sont idempotentes : une migration qu'on peut relancer
-- sans dégât vaut mieux qu'une migration qu'on n'ose pas relancer.

alter table bank_transaction
    add column if not exists document_ref varchar(80);

alter table bank_csv_mapping
    add column if not exists col_document integer not null default -1;
