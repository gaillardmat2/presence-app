-- Photo de profil des moniteurs.
--
-- Les octets vivent dans leur propre table : l'entite Monitor est rechargee a
-- chaque requete par le filtre de securite, et y stocker une image ferait
-- transiter la photo sur tout le trafic de l'application.
--
-- monitor.photo_updated_at suffit a savoir qu'une photo existe et a versionner
-- son URL, sans jamais lire les octets.

alter table monitor add column photo_updated_at timestamp;

create table monitor_photo (
    monitor_id   bigint       not null,
    content_type varchar(60)  not null,
    data         bytea        not null,
    updated_at   timestamp    not null,
    constraint pk_monitor_photo primary key (monitor_id),
    constraint fk_monitor_photo_monitor foreign key (monitor_id)
        references monitor (id) on delete cascade
);
