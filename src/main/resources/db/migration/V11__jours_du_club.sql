-- Les jours d'un club, et ses deux groupes de jours.
--
-- Jusqu'ici la regle etait ecrite en dur : dimanche d'un cote, mardi et samedi
-- de l'autre. Elle vivait dans le code, ce qui interdisait le jeudi a un club
-- qui en aurait eu besoin. Le club porte desormais lui-meme :
--   - training_days : les jours ou il tient cours ;
--   - deux groupes nommes, chacun avec ses jours.
--
-- Un eleve appartient a un seul groupe : ses jours doivent tenir entierement
-- dans l'un ou dans l'autre. Un club qui ne definit aucun groupe n'impose
-- aucune restriction.
--
-- Les valeurs par defaut reprennent exactement la regle precedente, de sorte
-- que l'existant se comporte comme avant. Elles sont des valeurs par defaut et
-- non un simple remplissage : sans defaut, la restauration d'une sauvegarde
-- anterieure deviendrait impossible.

alter table club add column training_days varchar(80) not null default 'SUNDAY,TUESDAY,SATURDAY';
alter table club add column track_a_name  varchar(60);
alter table club add column track_a_days  varchar(80);
alter table club add column track_b_name  varchar(60);
alter table club add column track_b_days  varchar(80);

update club
   set training_days = 'SUNDAY,TUESDAY,SATURDAY',
       track_a_name  = 'Dimanche',
       track_a_days  = 'SUNDAY',
       track_b_name  = 'Semaine',
       track_b_days  = 'TUESDAY,SATURDAY'
 where track_a_days is null and track_b_days is null;
