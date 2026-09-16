-- Chiffrement du compte bancaire et de l'indemnite du moniteur.
--
-- Deux colonnes de TEXTE, et non un numerique pour le montant : une valeur
-- chiffree n'est plus un nombre. On perd donc la possibilite de trier ou de
-- filtrer sur l'indemnite en SQL. C'est acceptable ici — aucune requete de
-- l'application ne le faisait, tous les totaux sont calcules en Java — et ce
-- serait redhibitoire sur une colonne qu'on agrege.
--
-- Le format stocke est « v1:<base64(iv + chiffre)> », AES-256-GCM, la cle
-- venant de la variable d'environnement APP_CRYPTO_KEY. La marque de version
-- en tete permet deux choses : reconnaitre une valeur encore en clair pendant
-- la reprise, et faire evoluer le format un jour sans deviner ce qu'on lit.
--
-- hourly_rate_cents N'EST PAS SUPPRIMEE ICI, et c'est deliberé. Elle contient
-- peut-etre deja des taux saisis, en clair, et une migration SQL ne sait pas
-- les chiffrer — la cle vit dans l'application, pas dans la base. Une reprise
-- a usage unique, cote application, les recopie chiffres dans la nouvelle
-- colonne puis VIDE celle-ci. Elle pourra etre supprimee par une migration
-- ulterieure, une fois la reprise passee en production.

alter table monitor add column if not exists payout_iban_enc varchar(512);
alter table monitor add column if not exists hourly_rate_enc varchar(512);
