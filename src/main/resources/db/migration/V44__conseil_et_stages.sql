-- Le conseil d'administration, son dépôt de documents, et les stages.
--
-- 1. LE RÔLE « MEMBRE DU CA »
-- Il ne se déduit d'aucun autre : le trésorier d'une ASBL n'encadre pas
-- forcément un groupe, et l'informaticien qui tient les sauvegardes ne siège
-- pas au conseil. C'est donc un drapeau à lui, indépendant du rôle moniteur,
-- gérant ou administrateur système, et il ouvre un seul endroit : le dépôt.
--
-- 2. LE DÉPÔT DU CA
-- Les documents vivent en base, comme les pièces justificatives : une ASBL qui
-- perd ses PV de réunion perd la preuve de ses décisions, et un lien vers un
-- fichier posé sur l'ordinateur de quelqu'un n'est pas un dépôt. Le contenu
-- n'entre PAS dans les sauvegardes (voir BackupService) : une sauvegarde est un
-- JSON stocké dans la même base, et y verser les documents la ferait grossir de
-- leur poids à chaque prise.
--
-- 3. LES STAGES ET ÉVÉNEMENTS PONCTUELS
-- Une séance hors calendrier : stage du samedi, passage de grades, démonstration.
-- Elle appartient au club et non à un groupe, parce qu'elle réunit justement
-- plusieurs groupes — et parfois des gens de l'extérieur, qui n'ont pas de
-- fiche d'élève. D'où un participant qui porte SOIT un élève, SOIT un nom libre.
-- Le montant demandé vit sur l'événement, ce qui a été payé sur le participant :
-- un tarif réduit se saisit sans toucher au tarif du stage.

alter table monitor add column if not exists board_member boolean not null default false;

create table if not exists board_document (
    id             bigserial primary key,
    club_id        bigint       not null references club (id),
    category       varchar(30)  not null,
    title          varchar(200) not null,
    doc_date       date,
    file_name      varchar(200) not null,
    content_type   varchar(100) not null,
    size_bytes     bigint       not null,
    content        bytea        not null,
    notes          varchar(500),
    uploaded_at    timestamp    not null default now(),
    uploaded_by_id bigint       references monitor (id) on delete set null
);

create index if not exists idx_board_document_club on board_document (club_id, category);

create table if not exists club_event (
    id             bigserial primary key,
    club_id        bigint       not null references club (id),
    title          varchar(160) not null,
    event_date     date         not null,
    place          varchar(160),
    notes          varchar(1000),
    -- Le prix demandé par participant. Zéro veut dire « gratuit », et non
    -- « pas encore décidé » : un stage gratuit est un cas ordinaire.
    fee_cents      bigint       not null default 0,
    -- La recette reportée au livre, une fois le stage encaissé. Nulle tant que
    -- personne ne l'a reportée ; « on delete set null » pour qu'effacer la
    -- ligne du livre ne fasse pas disparaître le stage avec elle.
    cash_entry_id  bigint       references cash_entry (id) on delete set null,
    created_at     timestamp    not null default now(),
    created_by_id  bigint       references monitor (id) on delete set null
);

create index if not exists idx_club_event_club on club_event (club_id, event_date);

create table if not exists club_event_participant (
    id            bigserial primary key,
    event_id      bigint    not null references club_event (id) on delete cascade,
    -- L'élève du club, ou rien s'il s'agit d'un participant extérieur.
    student_id    bigint    references student (id) on delete cascade,
    -- Le nom libre d'un participant extérieur, ou rien pour un élève.
    external_name varchar(160),
    present       boolean   not null default false,
    paid          boolean   not null default false,
    -- Ce que CE participant doit : vide veut dire « le tarif du stage ».
    amount_cents  bigint,
    registered_at timestamp not null default now(),
    constraint uk_event_student unique (event_id, student_id),
    constraint ck_event_participant_identite
        check (student_id is not null or external_name is not null)
);

create index if not exists idx_event_participant on club_event_participant (event_id);
