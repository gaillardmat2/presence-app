-- Photo d'un eleve, pour le reconnaitre sur le tapis.
--
-- Meme decoupage que pour les moniteurs, et pour la meme raison : les octets
-- vivent dans leur propre table, et la fiche de l'eleve ne porte qu'une date de
-- mise a jour. Elle suffit a savoir qu'une photo existe et a versionner son
-- URL, sans jamais lire l'image — ce qui compte sur une feuille d'appel qui
-- charge trente eleves d'un coup.
--
-- Le stockage est en bytea, jamais @Lob : sur PostgreSQL, @Lob se traduit en
-- oid et la validation du schema echoue au demarrage.

alter table student add column photo_updated_at timestamp;

create table student_photo (
    student_id   bigint       not null,
    content_type varchar(60)  not null,
    data         bytea        not null,
    updated_at   timestamp    not null,
    constraint pk_student_photo primary key (student_id),
    constraint fk_student_photo_student foreign key (student_id)
        references student (id) on delete cascade
);
