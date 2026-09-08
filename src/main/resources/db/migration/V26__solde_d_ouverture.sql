-- Le solde d'ouverture au 1er janvier.
--
-- <h2>Pourquoi il ne se calcule pas</h2>
--
-- Le livre ne contient que les MOUVEMENTS de l'exercice. Il sait ce qui est
-- entre et ce qui est sorti, jamais ce qu'il y avait avant : un club qui
-- commence a tenir ses comptes dans cette application en janvier 2026 n'a nulle
-- part les 3 412,55 EUR qui dormaient deja sur son compte. Ce montant se saisit
-- une fois, et c'est la seule facon d'afficher un solde reel plutot qu'une
-- variation.
--
-- <h2>Banque et caisse separement</h2>
--
-- Ce sont deux endroits ou l'argent se trouve, et le club les compte
-- separement : l'un se lit sur un extrait, l'autre en ouvrant une boite. Les
-- additionner des la saisie aurait rendu impossible le rapprochement de l'un
-- sans l'autre.
--
-- <h2>Les montants peuvent etre negatifs</h2>
--
-- Un compte a decouvert existe. Un solde stocke en entier non signe aurait
-- oblige a mentir sur ce cas-la, ou a le refuser.
--
-- <h2>Un seul par club et par exercice</h2>
--
-- La contrainte d'unicite n'est pas une precaution : deux soldes d'ouverture
-- pour la meme annee donneraient deux comptabilites, et rien ne dirait laquelle
-- est la bonne.

create table opening_balance (
    id            bigserial primary key,
    club_id       bigint    not null,
    year          integer   not null,
    bank_cents    bigint    not null default 0,
    cash_cents    bigint    not null default 0,
    note          varchar(500),
    created_at    timestamp not null,
    created_by_id bigint,
    constraint fk_ouverture_club   foreign key (club_id)       references club (id),
    constraint fk_ouverture_auteur foreign key (created_by_id) references monitor (id),
    constraint uk_ouverture_annee  unique (club_id, year)
);

create index idx_ouverture_club on opening_balance (club_id, year);
