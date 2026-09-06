-- Plusieurs jours d'entrainement : dimanche, mardi, samedi.
--
-- Les jours sont portes a trois endroits, et chacun repond a une question
-- differente :
--   - le groupe : quels jours ce groupe s'entraine-t-il ;
--   - l'eleve   : quels jours il vient (dimanche, ou mardi et/ou samedi) ;
--   - l'appartenance d'un moniteur a un club : quels jours il encadre.
--
-- Le format est une liste en clair, « SUNDAY,SATURDAY ». Une table de liaison
-- serait plus canonique, mais elle ajouterait trois jointures a chaque lecture
-- pour au plus trois valeurs prises dans un ensemble ferme.
--
-- La valeur par defaut est SUNDAY, et c'est deliberement une valeur par defaut
-- et non un simple remplissage : une sauvegarde prise avant cette migration ne
-- contient pas la colonne, et la restauration refuse justement les colonnes
-- obligatoires sans defaut. Les anciennes sauvegardes restent donc restaurables.

alter table training_group   add column training_days varchar(60) not null default 'SUNDAY';
alter table student          add column training_days varchar(60) not null default 'SUNDAY';
alter table club_membership  add column training_days varchar(60) not null default 'SUNDAY';

-- L'existant s'entrainait le dimanche : rien d'autre a reprendre.
update training_group  set training_days = 'SUNDAY' where training_days is null or training_days = '';
update student         set training_days = 'SUNDAY' where training_days is null or training_days = '';
update club_membership set training_days = 'SUNDAY' where training_days is null or training_days = '';
