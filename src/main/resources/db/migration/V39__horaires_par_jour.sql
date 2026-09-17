-- Un groupe, plusieurs jours, et pas forcement le meme horaire.
--
-- CE QUI NE MARCHAIT PAS
-- Un groupe portait UNE heure de debut et UNE heure de fin, valables pour tous
-- ses jours. La fiche le disait d'ailleurs en toutes lettres : « meme horaire
-- pour tous les jours d'entrainement du groupe ». Or un groupe qui s'entraine
-- le mardi de 18h30 a 20h et le dimanche de 10h a 11h30 est le cas courant, pas
-- l'exception : c'est le meme public, le meme moniteur, le meme travail -- deux
-- groupes n'auraient aucun sens. Il fallait donc choisir l'horaire le moins
-- faux, et la feuille d'appel du dimanche annoncait 18h30.
--
-- POURQUOI UNE TABLE, ET NON DEUX COLONNES DE PLUS
-- Parce que « deux jours » est une limite d'aujourd'hui, pas une regle. Des
-- colonnes start_time_2 / end_time_2 auraient fige cette limite dans le schema,
-- et il aurait fallu une migration le jour ou un groupe s'entraine trois fois.
-- Une ligne par jour ne pose pas la question.
--
-- POURQUOI LES COLONNES D'ORIGINE RESTENT
-- start_time et end_time sur training_group deviennent l'horaire PAR DEFAUT :
-- celui qu'on applique a un jour pour lequel rien n'a ete precise. Trois raisons
-- de les garder. Les groupes existants gardent exactement leur comportement,
-- sans ligne a creer. Un groupe a horaire unique -- la majorite -- se regle
-- toujours en deux champs, sans avoir a les recopier jour par jour. Et les
-- sauvegardes prises avant cette migration se restaurent telles quelles.
--
-- CE QUI N'EST PAS SUPPRIME
-- Rien. La migration n'ajoute qu'une table.

create table if not exists training_group_horaire (
    id          bigserial primary key,
    group_id    bigint      not null,
    -- Le jour, ecrit en clair (« TUESDAY »), comme partout ailleurs dans ce
    -- schema : voir training_days. Un entier aurait economise quelques octets
    -- et rendu tout export illisible.
    day_of_week varchar(12) not null,
    start_time  time,
    end_time    time,
    constraint fk_group_horaire_group foreign key (group_id)
        references training_group (id) on delete cascade,
    -- Un seul horaire par jour et par groupe. Sans cette contrainte, deux
    -- lignes contradictoires pour le mardi seraient possibles, et c'est l'ordre
    -- de lecture qui trancherait -- autant dire le hasard.
    constraint uk_group_horaire_jour unique (group_id, day_of_week)
);

create index if not exists idx_group_horaire_group on training_group_horaire (group_id);
