-- D'ou vient un extrait.
--
-- Un extrait depose a la main par un gerant et un extrait ramasse dans une
-- boite mail n'ont pas la meme force de preuve : le premier a ete choisi par
-- quelqu'un, le second est arrive tout seul. Quand une ligne parait fausse, la
-- premiere question est « qui a mis ce fichier la ? », et la reponse doit etre
-- en base plutot que dans un journal qui aura tourne.

alter table bank_statement add column source varchar(20) not null default 'MANUEL';

-- L'expediteur du message, quand l'extrait vient d'une boite mail. Nul pour un
-- depot manuel — l'auteur est alors dans imported_by_id.
alter table bank_statement add column sender varchar(180);
