-- Un moniteur peut encadrer plus d'un groupe dans le meme club.
--
-- La colonne club_membership.group_id reste : elle porte le groupe de
-- rattachement, celui qui s'ouvre a la connexion et qui sert de reference aux
-- statistiques. Elle n'est pas touchee, et rien de l'existant ne bouge.
--
-- Cette table ajoute les groupes encadres EN PLUS. Le cas qui l'a demandee :
-- une ceinture noire qui tient le cours du dimanche et vient aussi encadrer un
-- soir de semaine. Avant, l'ajouter au second groupe le retirait du premier —
-- un moniteur, un groupe — et l'ecran du groupe ne proposait meme pas son nom,
-- puisqu'il ne listait que les moniteurs sans groupe.
--
-- Pourquoi une table de liaison plutot qu'une colonne de plus : le nombre de
-- groupes n'est pas connu d'avance, et la question « qui encadre ce groupe »
-- doit se poser dans les deux sens.

create table if not exists monitor_extra_group (
    membership_id bigint not null,
    group_id      bigint not null,
    primary key (membership_id, group_id),
    constraint fk_meg_membership foreign key (membership_id)
        references club_membership (id) on delete cascade,
    constraint fk_meg_group foreign key (group_id)
        references training_group (id) on delete cascade
);

-- « Qui encadre ce groupe » est la question posee a chaque feuille d'appel.
create index if not exists idx_meg_group on monitor_extra_group (group_id);
