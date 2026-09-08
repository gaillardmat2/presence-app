-- Qui a corrige un temps preste, et quand.
--
-- Le temps preste sert a calculer une paie. Quand il est corrige apres coup
-- depuis l'administration — parce qu'un moniteur a oublie de l'encoder, ou
-- l'a saisi de travers — la question « pourquoi ai-je ete paye deux heures et
-- pas trois » doit avoir une reponse. Elle est ici.
--
-- Deux colonnes et non une : le nom sans la date ne dit pas si la correction
-- precede ou suit la contestation, et la date sans le nom ne dit a qui la
-- poser.
--
-- Elles restent VIDES pour un temps encode normalement sur la feuille d'appel :
-- il n'y a alors rien a expliquer, recorded_by dit deja qui a pris l'appel.

alter table monitor_attendance add column minutes_corrected_by_id bigint;
alter table monitor_attendance add column minutes_corrected_at timestamp;

alter table monitor_attendance
    add constraint fk_attendance_correcteur
    foreign key (minutes_corrected_by_id) references monitor (id);
