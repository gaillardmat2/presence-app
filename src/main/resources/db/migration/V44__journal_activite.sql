-- Journal d'activité de l'application.
--
-- CE QUE L'ON GARDE
-- Chaque requête métier utile (interaction) et chaque erreur y laisse une
-- ligne. Les fichiers statiques et le point de santé n'y figurent pas : ils
-- noieraient le journal sans rien dire d'utile.
--
-- PURGE DU LUNDI
-- Le lundi, on efface les lignes qui ne sont ni une erreur (erreur = false)
-- ni porteuses d'un code HTTP (http_status IS NULL). Les erreurs, et toute
-- ligne qui a un code HTTP (200 ou autre), restent.
--
-- PAS DE SECRETS
-- Pas de mot de passe, jeton, cookie ni corps de requête : seulement un
-- message court, la méthode, le chemin, et éventuellement l'acteur.

create table if not exists activity_log (
    id              bigserial primary key,
    created_at      timestamp    not null default now(),
    kind            varchar(20)  not null,
    erreur          boolean      not null default false,
    message         varchar(500) not null,
    http_status     integer,
    http_method     varchar(10),
    path            varchar(300),
    actor_id        bigint,
    actor_role      varchar(30)
);

create index if not exists idx_activity_log_created_at on activity_log (created_at desc);
create index if not exists idx_activity_log_purge
    on activity_log (erreur, http_status)
    where erreur = false and http_status is null;
