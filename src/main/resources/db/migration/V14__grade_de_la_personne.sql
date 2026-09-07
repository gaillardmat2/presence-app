-- Le grade appartient a la personne, pas a l'inscription.
--
-- V13 l'avait pose sur la fiche eleve, ce qui repondait a la demande : voir la
-- ceinture d'un eleve. La regle suivante l'a mis en defaut — encadrer en semaine
-- suppose la ceinture noire — car un moniteur qui n'est pas aussi inscrit comme
-- eleve n'avait alors aucun grade connu, et la regle etait invérifiable pour
-- presque tout le monde. Lui creer une fiche eleve fictive aurait recree le
-- doublon que V12 venait de supprimer.
--
-- Une ceinture est une propriete de quelqu'un. Elle rejoint donc person, d'ou
-- la fiche eleve ET la fiche moniteur la lisent.
--
-- Additive, comme les precedentes : les colonnes de student restent en place, et
-- une sauvegarde anterieure se restaure sans rien perdre.

alter table person add column belt_category varchar(10);
alter table person add column belt          varchar(40);

-- Reprise : le grade deja saisi sur une fiche eleve remonte sur sa personne.
update person
   set belt = (select max(s.belt) from student s
                where s.person_id = person.id and s.belt is not null)
 where exists (select 1 from student s
                where s.person_id = person.id and s.belt is not null);

-- La categorie se deduit du grade lui-meme : les constantes sont prefixees par
-- leur cursus. La lire ainsi evite de prendre le grade d'une fiche et la
-- categorie d'une autre, si une personne en avait deux.
update person
   set belt_category = case when belt like 'ENFANT%' then 'ENFANT' else 'ADULTE' end
 where belt is not null;

-- L'historique suit la personne. student_id devient facultatif : les lignes
-- deja ecrites le gardent, les suivantes n'en auront pas besoin.
alter table belt_change add column person_id bigint;
alter table belt_change add constraint fk_belt_change_person
    foreign key (person_id) references person (id) on delete cascade;

update belt_change
   set person_id = (select s.person_id from student s where s.id = belt_change.student_id);

alter table belt_change alter column student_id drop not null;

-- Les jours ou encadrer suppose la ceinture noire. Vide par defaut : aucune
-- restriction tant qu'un club n'en declare pas, plutot qu'une regle devinee a
-- partir des noms de jours. « La semaine » ne veut pas dire la meme chose
-- partout, et un club du jeudi n'a pas a heriter de la regle d'un autre.
alter table club add column black_belt_days varchar(80) not null default '';

-- La derogation, accordee par un administrateur, sur le rattachement au club :
-- elle vaut pour cette personne dans ce club-la, et nulle part ailleurs.
alter table club_membership add column weekday_exception boolean not null default false;
alter table club_membership add column weekday_exception_reason varchar(300);
alter table club_membership add column weekday_exception_at timestamp;
alter table club_membership add column weekday_exception_by_id bigint;
alter table club_membership add constraint fk_membership_exception_by
    foreign key (weekday_exception_by_id) references monitor (id) on delete set null;
