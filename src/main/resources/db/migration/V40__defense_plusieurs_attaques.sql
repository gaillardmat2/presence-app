-- Une defense repond a plusieurs attaques, et le catalogue s'analyse.
--
-- CE QUI NE MARCHAIT PAS
-- Une defense etait rattachee a UNE attaque. Or la meme defense repond souvent
-- a plusieurs : un ikkyo se travaille sur une saisie de poignet comme sur un
-- coup de poing direct. Il fallait donc la saisir autant de fois qu'elle avait
-- d'attaques, et la corriger autant de fois. Pire, le club se retrouvait avec
-- trois lignes que rien ne reliait entre elles alors qu'elles designent le
-- meme geste.
--
-- CE QUE DEVIENT L'ANCIENNE COLONNE
-- attaque_id est recopiee dans la table de liaison, puis rendue NULLABLE et
-- laissee en place. Elle n'est plus mappee par l'entite -- une colonne en trop
-- ne fait pas echouer la validation d'Hibernate, une colonne NOT NULL non
-- remplie, si. La laisser permet a une sauvegarde anterieure de se restaurer,
-- et elle partira au nettoyage.
--
-- LA CONTRAINTE D'UNICITE SUIT
-- Elle portait sur (club, attaque, nom, niveau). L'attaque n'etant plus une
-- propriete de la defense, elle devient (club, nom, niveau) : deux defenses du
-- meme nom au meme niveau sont la meme defense, quelles que soient les attaques
-- qu'elle accepte.

create table if not exists cours_technique_attaque (
    id           bigserial primary key,
    technique_id bigint not null,
    attaque_id   bigint not null,
    constraint fk_cours_ta_technique foreign key (technique_id)
        references cours_technique (id) on delete cascade,
    constraint fk_cours_ta_attaque foreign key (attaque_id)
        references cours_attaque (id) on delete cascade,
    constraint uk_cours_technique_attaque unique (technique_id, attaque_id)
);

create index if not exists idx_cours_ta_attaque on cours_technique_attaque (attaque_id);

-- La reprise. « on conflict do nothing » parce que la migration doit pouvoir
-- etre rejouee sur une base ou elle a deja tourne a moitie.
insert into cours_technique_attaque (technique_id, attaque_id)
select id, attaque_id from cours_technique where attaque_id is not null
on conflict (technique_id, attaque_id) do nothing;

alter table cours_technique alter column attaque_id drop not null;

alter table cours_technique drop constraint if exists uk_cours_technique_nom;
alter table cours_technique
    add constraint uk_cours_technique_nom unique (club_id, nom, niveau);

-- ------------------------------------------------- l'analyse de coherence
--
-- POURQUOI ELLE EST STOCKEE
-- Le club veut que les defenses d'un meme cours se tiennent : pas quatre
-- projections d'affilee, pas deux gestes qui se contredisent. C'est un jugement
-- technique, et c'est ce qu'on demande a l'IA. Mais le demander a chaque cours
-- genere ferait une quarantaine d'appels reseau pour une saison, donc plusieurs
-- minutes d'attente sur un bouton -- et une facture pour un resultat qui ne
-- change pas d'un cours a l'autre.
--
-- L'analyse porte sur le CATALOGUE, pas sur un cours. Elle est donc calculee
-- une fois, gardee ici, et refaite seulement quand le programme a change ou
-- qu'elle a suffisamment vieilli. La generation, elle, reste instantanee.
--
-- « empreinte » resume l'etat du catalogue au moment de l'analyse : si elle
-- differe, le programme a bouge et l'analyse est perimee. Une date seule
-- n'aurait pas suffi -- ajouter dix defenses le lendemain d'une analyse la rend
-- fausse sans la vieillir.
create table if not exists cours_coherence (
    id          bigserial primary key,
    club_id     bigint      not null,
    empreinte   varchar(80) not null,
    -- « analyse_json » et non « analyse » : ANALYSE est un mot reserve de
    -- PostgreSQL, et la table refusait de se creer sur une erreur de syntaxe
    -- qui pointait la ligne suivante.
    analyse_json text,
    analysee_le timestamp   not null default now(),
    -- Le prochain rendez-vous, tire au hasard entre trois et six semaines a
    -- l'ecriture. Fixe, tous les clubs auraient rafraichi le meme jour ; et un
    -- delai qu'on lit dans la table se verifie, alors qu'un delai calcule a la
    -- volee se devine.
    a_refaire_le timestamp,
    constraint fk_cours_coherence_club foreign key (club_id) references club (id) on delete cascade,
    constraint uk_cours_coherence_club unique (club_id)
);
