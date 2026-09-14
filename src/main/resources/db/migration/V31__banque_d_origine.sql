-- La banque d'origine d'un extrait, déclarée au moment de l'import.
--
-- Un CSV ne porte aucune signature : rien dans le fichier ne dit quelle banque
-- l'a produit. On la demande donc, et on la retient — sur l'extrait pour savoir
-- d'où vient chaque import, et sur le réglage des colonnes pour qu'un club qui
-- tiendrait deux comptes puisse régler les deux sans que l'un casse l'autre.

-- ---------------------------------------------------------------- l'extrait

alter table bank_statement
    add column if not exists bank varchar(30);

-- Tous les extraits déjà importés viennent d'ING. Les laisser vides serait
-- exact au sens strict et inutile en pratique : on sait d'où ils viennent.
update bank_statement set bank = 'ING' where bank is null;

-- ---------------------------------------------------------------- le réglage

alter table bank_csv_mapping
    add column if not exists bank varchar(30);

update bank_csv_mapping set bank = 'ING' where bank is null;

alter table bank_csv_mapping
    alter column bank set not null;

-- La table était « un réglage par club » : club_id portait une contrainte
-- d'unicité posée en ligne, que PostgreSQL a nommée <table>_<colonne>_key. Elle
-- interdit désormais le second réglage, celui d'une deuxième banque — on la
-- remplace par l'unicité du couple.
alter table bank_csv_mapping
    drop constraint if exists bank_csv_mapping_club_id_key;

alter table bank_csv_mapping
    drop constraint if exists uk_bank_csv_mapping_club_banque;

alter table bank_csv_mapping
    add constraint uk_bank_csv_mapping_club_banque unique (club_id, bank);
