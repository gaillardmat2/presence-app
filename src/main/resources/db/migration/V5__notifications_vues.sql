-- Date de derniere ouverture de l'ecran des notifications.
--
-- Les alertes portent deja leur propre etat de lecture, ligne par ligne. Les
-- evenements de compte, eux, ne se traitent pas : ils se lisent. Une seule date
-- par moniteur suffit donc a savoir ce qui est nouveau, et evite une colonne
-- d'etat sur chaque ligne du journal.
--
-- Nulle tant que l'ecran n'a jamais ete ouvert : tout le journal est alors neuf.

alter table monitor add column notifications_seen_at timestamp;
