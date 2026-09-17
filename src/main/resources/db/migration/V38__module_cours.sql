-- Le module Cours : le programme technique du club, et les seances qu'il engendre.
--
-- CE QUE LE CLUB FAISAIT AVANT
-- Le contenu d'un cours se decidait sur le pas de la porte, ou se recopiait
-- d'un carnet. Deux consequences, et la seconde est la plus couteuse : une
-- technique pouvait etre vue trois dimanches de suite dans un groupe et jamais
-- dans l'autre, et rien ne disait ou l'on en etait dans la progression d'une
-- ceinture. Ce que le club sait faire -- la liste des attaques, des defenses et
-- des cles finales -- n'etait ecrit nulle part.
--
-- LE CATALOGUE, ET POURQUOI IL EST EN TROIS MORCEAUX
-- Une attaque est peu nombreuse et se repete : elle merite sa table, pour etre
-- choisie dans une liste plutot que ressaisie, et pour qu'on puisse la
-- renommer une fois. Une cle finale de meme. La defense, elle, est la ligne
-- utile : c'est elle qui porte la ceinture a laquelle la technique se voit, et
-- c'est sur elle que se branche la generation.
--
-- POURQUOI UNE TABLE DE JOINTURE POUR LES CLES FINALES
-- « Pour une defense, il peut exister plusieurs cles finales, mais on en pioche
-- une par technique. » Une colonne unique aurait fige le choix a la saisie ;
-- une liste separee par des virgules aurait interdit de renommer une cle.
-- La jointure dit exactement ce que le club a voulu dire.
--
-- LES SEANCES SONT DES DONNEES, PAS UN CALCUL
-- On aurait pu ne rien stocker et recalculer le cours a chaque affichage. Ce
-- serait faux : un cours qui a eu lieu ne doit plus changer, et un commentaire
-- ecrit apres coup n'a de sens qu'attache a ce qui a reellement ete travaille
-- ce jour-la. Les seances sont donc ecrites, et la regeneration ne touche
-- jamais le passe.
--
-- CE QUI N'EST PAS SUPPRIME
-- Rien. Cette migration n'ajoute que des colonnes et des tables, pour qu'une
-- sauvegarde anterieure se restaure sans rien perdre.

-- --------------------------------------------------------------- le droit

-- Faux par defaut, et c'est le point : la matiere pedagogique d'un club ne
-- s'ouvre pas toute seule. Un gerant ou un administrateur systeme n'a pas
-- besoin de la case, il l'a d'office.
alter table club_membership
    add column if not exists module_cours boolean not null default false;

-- Le compteur de variation d'un groupe : il change de valeur a chaque retour
-- valide, et c'est lui qui fait qu'un nouveau tirage differe du precedent. Il
-- est stocke, et non deduit de l'heure ou du nombre de commentaires : deduit du
-- nombre de commentaires, corriger deux fois le retour d'un meme cours ne
-- changeait rien ; deduit de l'heure, relancer une generation sans avoir rien
-- dit rebattait tout le trimestre.
alter table training_group
    add column if not exists cours_variation integer not null default 0;

-- ------------------------------------------------------------ le catalogue

create table if not exists cours_attaque (
    id          bigserial primary key,
    club_id     bigint       not null,
    nom         varchar(120) not null,
    actif       boolean      not null default true,
    created_at  timestamp    not null default now(),
    constraint fk_cours_attaque_club foreign key (club_id) references club (id),
    constraint uk_cours_attaque_nom unique (club_id, nom)
);

create table if not exists cours_cle_finale (
    id          bigserial primary key,
    club_id     bigint       not null,
    nom         varchar(120) not null,
    actif       boolean      not null default true,
    created_at  timestamp    not null default now(),
    constraint fk_cours_cle_club foreign key (club_id) references club (id),
    constraint uk_cours_cle_nom unique (club_id, nom)
);

create table if not exists cours_technique (
    id          bigserial primary key,
    club_id     bigint       not null,
    attaque_id  bigint       not null,
    nom         varchar(160) not null,
    -- Cle, projection, frappe... Ce n'est pas la defense elle-meme mais sa
    -- famille : elle sert a equilibrer un cours, et a donner a l'assistant de
    -- quoi comprendre une remarque du type « trop de projections ».
    famille     varchar(20)  not null default 'AUTRE',
    -- La ceinture a laquelle la technique se voit. Les ceintures au-dessus la
    -- connaissent : la generation lit « niveau <= celui du groupe vise ».
    niveau      varchar(40)  not null,
    actif       boolean      not null default true,
    created_at  timestamp    not null default now(),
    constraint fk_cours_technique_club foreign key (club_id) references club (id),
    constraint fk_cours_technique_attaque foreign key (attaque_id) references cours_attaque (id),
    constraint uk_cours_technique_nom unique (club_id, attaque_id, nom, niveau)
);

create index if not exists idx_cours_technique_club on cours_technique (club_id, niveau);

-- Une table de liaison, avec un identifiant propre. Une cle primaire composite
-- aurait suffi au modele, mais la sauvegarde lit et reecrit les lignes par leur
-- identifiant : sans colonne « id », cette table serait silencieusement absente
-- des sauvegardes, exactement comme monitor_extra_group l'a ete avant V29.
create table if not exists cours_technique_cle (
    id           bigserial primary key,
    technique_id bigint not null,
    cle_id       bigint not null,
    constraint uk_cours_technique_cle unique (technique_id, cle_id),
    constraint fk_cours_tc_technique foreign key (technique_id) references cours_technique (id) on delete cascade,
    constraint fk_cours_tc_cle foreign key (cle_id) references cours_cle_finale (id) on delete cascade
);

-- -------------------------------------------------------------- les seances

create table if not exists cours_seance (
    id             bigserial primary key,
    group_id       bigint    not null,
    seance_date    date      not null,
    attaque_id     bigint,
    generated_at   timestamp not null default now(),
    -- Le retour ecrit apres le cours, tel que le moniteur l'a ecrit. Il est
    -- conserve en clair et jamais reecrit : c'est la trace de ce qui s'est
    -- passe, et la consigne qui en decoule est un champ a part.
    commentaire    text,
    commentaire_at timestamp,
    commentaire_by_id bigint,
    -- Ce que la remarque est devenue : une consigne courte que la generation
    -- suivante applique. Separee du commentaire pour qu'on puisse relire l'un
    -- sans croire que l'autre est parole d'evangile.
    consigne       text,
    constraint fk_cours_seance_group foreign key (group_id) references training_group (id),
    constraint fk_cours_seance_attaque foreign key (attaque_id) references cours_attaque (id),
    constraint fk_cours_seance_auteur foreign key (commentaire_by_id) references monitor (id),
    constraint uk_cours_seance_group_date unique (group_id, seance_date)
);

create index if not exists idx_cours_seance_date on cours_seance (seance_date);

create table if not exists cours_ligne (
    id            bigserial primary key,
    seance_id     bigint      not null,
    -- La sous-division : une ceinture, toutes representees dans chaque cours.
    niveau        varchar(40) not null,
    -- « position » est un mot-cle SQL : « rang » evite d'avoir a le citer.
    rang          int         not null,
    technique_id  bigint      not null,
    -- Une seule cle finale par ligne, piochee parmi celles que la defense
    -- propose. Nulle quand la defense n'en propose aucune : la cle finale est
    -- facultative, et une case vide vaut mieux qu'une invention.
    cle_id        bigint,
    constraint fk_cours_ligne_seance foreign key (seance_id) references cours_seance (id) on delete cascade,
    constraint fk_cours_ligne_technique foreign key (technique_id) references cours_technique (id),
    constraint fk_cours_ligne_cle foreign key (cle_id) references cours_cle_finale (id)
);

create index if not exists idx_cours_ligne_seance on cours_ligne (seance_id, niveau, rang);
