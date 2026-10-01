-- Une cotisation se doit par personne, pas seulement par élève.
--
-- Élèves, moniteurs et administrateurs du club paient tous. Une personne qui
-- encadre sans fiche élève n'avait aucun moyen d'être marquée : la ligne
-- exigeait un student_id. La personne et le club portent désormais le
-- paiement. L'élève, quand il existe, reste renseigné pour les listes et les
-- exports qui lisent encore la fiche.
--
-- L'absence de ligne vaut toujours « non payé ». student_id devient facultatif.
-- club_id et person_id le sont aussi : une sauvegarde antérieure à cette
-- migration ne les contient pas, et une colonne obligatoire sans défaut
-- rendrait sa restauration impossible. Les nouvelles lignes remplissent les
-- deux. Le club n'est pas « not null » pour la même raison.
--
-- Supprimer l'élève ne doit plus emporter le paiement si la personne reste
-- moniteur : le service détache student_id avant. Sinon la cascade d'origine
-- continue d'effacer la ligne avec la fiche.

alter table cotisation_payee add column if not exists person_id bigint;
alter table cotisation_payee add column if not exists club_id bigint;

update cotisation_payee c
   set person_id = s.person_id,
       club_id = g.club_id
  from student s
  join training_group g on g.id = s.group_id
 where c.student_id = s.id
   and (c.person_id is null or c.club_id is null);

alter table cotisation_payee alter column student_id drop not null;

alter table cotisation_payee
    drop constraint if exists fk_cotisation_payee_person;
alter table cotisation_payee
    add constraint fk_cotisation_payee_person
    foreign key (person_id) references person (id) on delete cascade;

alter table cotisation_payee
    drop constraint if exists fk_cotisation_payee_club;
alter table cotisation_payee
    add constraint fk_cotisation_payee_club
    foreign key (club_id) references club (id);

create index if not exists idx_cotisation_payee_personne
    on cotisation_payee (person_id, club_id, season);
