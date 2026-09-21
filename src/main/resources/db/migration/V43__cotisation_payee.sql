-- Cotisation payée : un oui ou un non, par élève et par saison.
--
-- CE QUE LE CLUB DEMANDE
-- Savoir d'un coup d'œil qui a payé sa cotisation, et le cocher à la main.
-- Sans montant, sans rattachement bancaire : l'ancien écran de la
-- comptabilité, qui déduisait le « payé » des versements inscrits au livre,
-- est retiré à la demande du club. Ses données (le barème fee_rate, et les
-- versements du livre qui portent une personne et une saison) restent en
-- base, intactes : rien n'est effacé, elles ne sont simplement plus lues.
--
-- UNE LIGNE = PAYÉ
-- L'absence de ligne vaut « non payé ». Il n'y a donc pas de troisième état à
-- interpréter, et remettre un élève à « non » efface la ligne.
--
-- PAR SAISON
-- Une cotisation se doit par saison sportive (septembre à août) : l'année
-- stockée est celle où la saison commence, comme partout dans l'application.
-- Certains paient la saison suivante dès juin : rien n'empêche une ligne pour
-- la saison qui n'a pas encore commencé.
--
-- L'élève part avec ses cotisations (on delete cascade), comme avec son
-- registre. Le moniteur qui a coché, lui, peut disparaître sans rien bloquer.

create table if not exists cotisation_payee (
    id           bigserial primary key,
    student_id   bigint    not null references student (id) on delete cascade,
    season       integer   not null,
    marked_at    timestamp not null default now(),
    marked_by_id bigint    references monitor (id) on delete set null,
    constraint uk_cotisation_payee unique (student_id, season)
);

create index if not exists idx_cotisation_payee_season on cotisation_payee (season);
