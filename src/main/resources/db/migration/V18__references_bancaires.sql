-- Ce qui permettra de rapprocher une facture d'un mouvement bancaire.
--
-- La lecture automatique d'une piece rend bien plus que la date et le montant :
-- elle rend la communication structuree et l'IBAN de la contrepartie. Ces deux
-- valeurs sont exactement celles qui, plus tard, feront correspondre une ligne
-- d'extrait bancaire a une ligne du livre — bien mieux qu'un montant et une
-- date, qui se ressemblent tous en fin de trimestre.
--
-- Elles sont donc enregistrees des maintenant, meme si le rapprochement
-- n'existe pas encore : les jeter aujourd'hui obligerait a redemander demain
-- ce que la piece disait deja.

-- La communication structuree belge : +++123/4567/89012+++. Stockee telle
-- qu'elle est lue, sans normalisation — c'est le rapprochement qui comparera,
-- et il saura ignorer les separateurs.
alter table cash_entry add column structured_reference varchar(30);

-- L'IBAN d'en face : celui du fournisseur sur une facture, celui du membre sur
-- un versement de cotisation.
alter table cash_entry add column counterparty_iban varchar(40);

-- Le nom d'en face, tel qu'il figure sur la piece. Le libelle du mouvement
-- reste libre et raconte ce qui a ete achete ; celui-ci nomme QUI, et c'est ce
-- que l'extrait bancaire donnera de son cote.
alter table cash_entry add column counterparty_name varchar(120);
