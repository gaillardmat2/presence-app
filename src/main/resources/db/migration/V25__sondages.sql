-- Le module Sondages : formulaires, reponses, participations.
--
-- <h2>Pourquoi une table de participation separee</h2>
--
-- Un sondage peut etre anonyme. La promesse doit alors tenir au niveau du
-- STOCKAGE et pas seulement de l'affichage : survey_response.monitor_id reste
-- vide, il n'y a rien a retrouver. Mais on veut quand meme empecher quelqu'un
-- de repondre deux fois, et savoir qui n'a pas encore repondu pour relancer.
--
-- D'ou survey_participation : « cette personne a participe », sans aucun lien
-- vers SA reponse. Les deux informations existent, et rien ne permet de les
-- rapprocher. Les mettre dans la meme table aurait rendu l'anonymat decoratif.
--
-- <h2>Le jeton public</h2>
--
-- Un sondage ouvert a tous se partage par un lien secret. Le jeton est long et
-- tire au hasard : c'est lui, et rien d'autre, qui donne acces au formulaire.
-- Il ne remplace pas une authentification — un lien se transfere — et c'est
-- pourquoi un sondage public ne peut pas etre nominatif de force.
--
-- <h2>Les reponses sont du texte</h2>
--
-- Une reponse a choix multiple est stockee comme les valeurs choisies, une par
-- ligne. Une table de valeurs par reponse aurait ete plus propre en theorie ;
-- en pratique, une reponse ne se relit jamais qu'entiere, et la lecture d'un
-- sondage de trente questions serait devenue trente jointures.

create table survey (
    id             bigserial primary key,
    club_id        bigint        not null,
    title          varchar(160)  not null,
    description    varchar(2000),
    status         varchar(20)   not null,
    audience       varchar(20)   not null,
    anonymous      boolean       not null default false,
    public_token   varchar(48),
    opens_on       date,
    closes_on      date,
    created_at     timestamp     not null,
    created_by_id  bigint,
    constraint fk_survey_club   foreign key (club_id)       references club (id),
    constraint fk_survey_auteur foreign key (created_by_id) references monitor (id),
    constraint uk_survey_token  unique (public_token)
);

create index idx_survey_club on survey (club_id, status);

create table survey_question (
    id         bigserial primary key,
    survey_id  bigint       not null,
    position   integer      not null,
    type       varchar(20)  not null,
    label      varchar(300) not null,
    help       varchar(500),
    required   boolean      not null default false,
    choices    varchar(2000),
    constraint fk_question_survey foreign key (survey_id) references survey (id) on delete cascade
);

create index idx_question_survey on survey_question (survey_id, position);

create table survey_response (
    id           bigserial primary key,
    survey_id    bigint    not null,
    submitted_at timestamp not null,
    -- Vide sur un sondage anonyme, et vide sur un sondage public : dans les
    -- deux cas il n'y a personne a nommer.
    monitor_id   bigint,
    constraint fk_response_survey  foreign key (survey_id)  references survey (id) on delete cascade,
    constraint fk_response_monitor foreign key (monitor_id) references monitor (id)
);

create index idx_response_survey on survey_response (survey_id, submitted_at);

create table survey_answer (
    id          bigserial primary key,
    response_id bigint        not null,
    question_id bigint        not null,
    value       varchar(4000),
    constraint fk_answer_response foreign key (response_id) references survey_response (id) on delete cascade,
    constraint fk_answer_question foreign key (question_id) references survey_question (id) on delete cascade
);

create index idx_answer_response on survey_answer (response_id);

create table survey_participation (
    survey_id     bigint    not null,
    monitor_id    bigint    not null,
    participated_at timestamp not null,
    primary key (survey_id, monitor_id),
    constraint fk_participation_survey  foreign key (survey_id)  references survey (id) on delete cascade,
    constraint fk_participation_monitor foreign key (monitor_id) references monitor (id) on delete cascade
);
