-- La colonne « attaque_id » heritee cesse de retenir les attaques.
--
-- CE QUI NE MARCHAIT PAS
-- V40 a deplace le lien defense -> attaque dans une table de liaison, recopie
-- l'ancienne colonne dedans, et rendu cette colonne nullable. Elle l'a laissee
-- en place a dessein : une colonne en trop ne fait pas echouer la validation
-- d'Hibernate, et une sauvegarde anterieure peut encore se restaurer.
--
-- Mais elle a laisse AUSSI la cle etrangere de V38, qui n'a pas de « on delete ».
-- Sur tout club existant, les valeurs recopiees y sont donc restees, et la base
-- refusait desormais de supprimer une attaque : le bouton « Supprimer » du
-- programme technique effacait les cours a venir, puis tombait sur la
-- contrainte et rendait une erreur 500. La transaction annulait tout, sans un
-- mot expliquant pourquoi.
--
-- Rien n'est perdu : le lien vit dans cours_technique_attaque depuis V40, et
-- c'est lui que l'application lit. On vide donc la colonne et on retire la
-- contrainte. La colonne reste, vide, pour les restaurations anterieures.

alter table cours_technique drop constraint if exists fk_cours_technique_attaque;

update cours_technique set attaque_id = null where attaque_id is not null;
