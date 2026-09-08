-- Les cotisations : ce qui est attendu, ce qui est verse, et par qui.
--
-- Trois ajouts, et pas de table « paiement ».
--
-- 1. cash_entry.person_id et cash_entry.fee_season
--
-- Une cotisation versee EST une recette du livre. Lui donner sa propre table
-- aurait cree une seconde verite : un paiement enregistre d'un cote, une
-- recette de l'autre, et la question « pourquoi les deux ne tombent pas
-- pareil ? » posee tous les ans. Deux colonnes sur la ligne du livre suffisent
-- a dire de qui elle vient et pour quelle saison. Un versement en deux fois
-- fait deux lignes, ce qui est exactement ce que la banque a vu.
--
-- Les deux colonnes sont nullables : l'immense majorite des lignes du livre ne
-- sont pas des cotisations.
--
-- 2. fee_rate — le bareme
--
-- Le montant attendu, par club et par SAISON (septembre a aout), avec autant de
-- tarifs que le club en pratique : adulte, enfant, second membre d'une famille.
-- La saison est stockee par son annee de depart : 2025 vaut « 2025-2026 ».
-- L'exercice comptable, lui, reste l'annee civile — une cotisation de septembre
-- 2025 est une recette 2025 et appartient a la saison 2025-2026. Les deux
-- notions coexistent parce que le club et le greffe ne comptent pas pareil.
--
-- 3. club.mutuelles
--
-- Les libelles de virement portent souvent, a cote du nom du membre, le nom
-- d'une mutuelle. L'application en connait la liste courante ; cette colonne
-- laisse chaque club ajouter les siennes, une par ligne. Elle ne sert qu'a
-- RECONNAITRE une ligne bancaire : aucune mutuelle n'est jamais rattachee a une
-- personne, ni stockee sur sa fiche.

alter table cash_entry add column person_id bigint;
alter table cash_entry add column fee_season integer;

alter table cash_entry
    add constraint fk_cash_entry_person foreign key (person_id) references person (id);

create index idx_cash_entry_person on cash_entry (person_id, fee_season);

create table fee_rate (
    id            bigserial primary key,
    club_id       bigint       not null,
    season        integer      not null,
    label         varchar(80)  not null,
    amount_cents  bigint       not null,
    belt_category varchar(10),
    created_at    timestamp    not null,
    created_by_id bigint,
    constraint fk_fee_rate_club    foreign key (club_id)       references club (id),
    constraint fk_fee_rate_auteur  foreign key (created_by_id) references monitor (id),
    constraint uk_fee_rate_libelle unique (club_id, season, label)
);

create index idx_fee_rate_saison on fee_rate (club_id, season);

alter table club add column mutuelles varchar(600);
