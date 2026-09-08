-- Une alerte, plusieurs paires d'yeux.
--
-- Une alerte a UN destinataire — le moniteur responsable du groupe — et c'est
-- lui qui recoit le courriel. Mais l'equipe encadre ensemble : les autres
-- moniteurs du groupe doivent voir passer la meme information, sinon celui qui
-- est sur le tapis ce jour-la ignore qu'une famille doit etre contactee.
--
-- La pop-up s'ouvre donc a tous les moniteurs du groupe. Ce qui obligeait a
-- ranger le « vu » ailleurs : alert.popup_dismissed_at est UNE colonne pour
-- toute l'alerte, et le premier qui aurait clique « Plus tard » l'aurait fait
-- disparaitre pour le responsable aussi. Chacun a maintenant son propre vu.
--
-- alert.popup_dismissed_at reste en place, inutilisee pour l'affichage : elle
-- porte l'historique des alertes deja ecartees, et la supprimer rendrait
-- irrestaurables les sauvegardes d'hier.

create table alert_popup_seen (
    alert_id   bigint    not null,
    monitor_id bigint    not null,
    seen_at    timestamp not null,

    primary key (alert_id, monitor_id),
    constraint fk_popup_seen_alert foreign key (alert_id) references alert (id) on delete cascade,
    constraint fk_popup_seen_monitor foreign key (monitor_id) references monitor (id) on delete cascade
);

-- Ce qui a deja ete ecarte par son destinataire l'est pour lui, et pour lui
-- seul : sans cette reprise, toutes les alertes closes d'hier rouvriraient une
-- pop-up ce soir.
insert into alert_popup_seen (alert_id, monitor_id, seen_at)
select a.id, a.target_monitor_id, a.popup_dismissed_at
  from alert a
 where a.popup_dismissed_at is not null
   and a.target_monitor_id is not null;
