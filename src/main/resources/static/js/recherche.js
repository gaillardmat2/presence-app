/* Presences — recherche.js
   La barre de recherche des listes (eleves, moniteurs, livre, banque...).

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

    // -------------------------------------------------------- la recherche
    //
    // Une barre qui réduit la liste sous les doigts, sans recharger la page.
    //
    // POURQUOI DANS LA PAGE, ET NON SUR LE SERVEUR
    // Aucun écran de l'application ne pagine : chaque liste rend toutes ses
    // lignes d'un coup. Ce qu'on cherche est donc déjà là, et un aller-retour
    // réseau par lettre tapée n'apprendrait rien de plus — au dojo, sur un
    // réseau qui s'endort, il coûterait même la réactivité qui fait tout
    // l'intérêt du geste. Sans JavaScript, la barre ne s'affiche pas du tout :
    // la liste entière reste lisible, c'est-à-dire le comportement d'avant.
    //
    // LE CONTRAT DU GABARIT
    //   data-recherche          le bloc ; marqueur fixe posé sur le conteneur
    //   data-recherche-champ    le champ de saisie
    //   data-recherche-ligne    chaque ligne filtrable
    //   data-recherche-texte    facultatif : ce sur quoi porte la recherche,
    //                           quand le texte affiché ne suffit pas
    //   data-recherche-compte   reçoit « 12 sur 48 »
    //   data-recherche-vide     le message montré quand rien ne correspond
    //   data-recherche-groupe   un sous-ensemble — une rubrique, une semaine —
    //                           qui s'efface quand aucune de ses lignes ne
    //                           reste : sans quoi l'écran garderait des titres
    //                           suivis de rien
    //   data-recherche-entier   un chiffre qui n'a de sens que sur la liste
    //                           entière — un solde d'ouverture, un total
    //                           général — et qui s'efface donc dès qu'un
    //                           filtre est posé, plutôt que de mentir
    //   data-recherche-total    une cellule de total à recalculer, portant
    //                           data-recherche-calcul : recettes, depenses,
    //                           solde ou nombre. Les lignes portent alors
    //                           data-recherche-montant, en centimes signés.
    //
    // Les quatre premiers sont des marqueurs : ils s'écrivent en dur, jamais
    // par th:attr — un attribut posé par une expression disparaît quand elle
    // vaut null, et la fonction ne s'installerait pas. Les deux derniers, eux,
    // portent une valeur et ne servent jamais de sélecteur.

    function sansAccent(texte) {
        // « Gaëlle » doit se trouver en tapant « gaelle » : personne ne pose un
        // tréma dans une barre de recherche.
        return (texte || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    }

    function texteSansCommandes(ligne) {
        // Le texte d'une ligne, SANS ses boutons. Sinon « désactivé » trouvait
        // tous les moniteurs actifs — ceux qui portent un bouton « Désactiver »
        // — et « supprimer » trouvait toutes les lignes. On cherche dans ce que
        // la ligne dit, pas dans ce qu'on peut en faire.
        var copie = ligne.cloneNode(true);
        copie.querySelectorAll('button, .btn, select, .actions, [data-recherche-ignorer]')
            .forEach(function (commande) {
                commande.remove();
            });
        return copie.textContent;
    }

    function montantEnTexte(centimes) {
        // Exactement la forme qu'écrit le serveur (CashEntry.format) : deux
        // décimales, une virgule, pas de séparateur de milliers. Deux écritures
        // du même montant sur le même écran se liraient comme deux montants.
        var absolu = Math.abs(centimes);
        var texte = Math.floor(absolu / 100) + ',' + ('0' + (absolu % 100)).slice(-2);
        return centimes < 0 ? '-' + texte : texte;
    }

    function equiperRecherche() {
        document.querySelectorAll('[data-recherche]').forEach(function (bloc) {
            var champ = bloc.querySelector('[data-recherche-champ]');
            var lignes = bloc.querySelectorAll('[data-recherche-ligne]');
            if (!champ || !lignes.length) {
                return;
            }
            // Le gabarit la rend masquée : sans ce script, ou sans ligne à
            // filtrer, un champ qui ne fait rien serait pire que pas de champ.
            var barre = champ.closest('.recherche');
            if (barre) {
                barre.hidden = false;
            }

            var compte = bloc.querySelector('[data-recherche-compte]');
            var vide = bloc.querySelector('[data-recherche-vide]');
            var totaux = bloc.querySelectorAll('[data-recherche-total]');
            var groupes = bloc.querySelectorAll('[data-recherche-groupe]');
            var entiers = bloc.querySelectorAll('[data-recherche-entier]');

            // Le texte de chaque ligne est lu une fois pour toutes. Le relire à
            // chaque lettre ferait parcourir tout le tableau à chaque frappe —
            // cinq cents lignes de livre comptable, sur un téléphone.
            var textes = [];
            var surLeNom = false;
            lignes.forEach(function (ligne) {
                // Une valeur lue, jamais un sélecteur : posée par th:attr, elle
                // disparaît quand le nom est nul, et la ligne retombe alors sur
                // son texte complet au lieu de devenir introuvable.
                var nom = ligne.getAttribute('data-recherche-texte');
                if (nom) {
                    surLeNom = true;
                }
                textes.push(sansAccent(nom || texteSansCommandes(ligne)));
            });
            // Une liste qui ne cherche que sur le nom le dit dans le champ :
            // sinon, taper un numéro de téléphone visible dans le tableau et
            // ne rien trouver passerait pour une panne.
            if (surLeNom) {
                champ.placeholder = 'Rechercher un nom…';
            }

            // Les totaux tels que le serveur les a écrits, gardés pour être
            // rendus TELS QUELS dès que la barre est vide. Les recalculer à vide
            // aurait suffi dans la plupart des cas, pas dans tous : le livre
            // filtré « à classer » affiche volontairement les totaux de
            // l'exercice entier sous une liste partielle, et les remplacer par
            // la somme des lignes montrées au chargement de la page les aurait
            // faussés — y compris sur la feuille imprimée.
            var origines = [];
            totaux.forEach(function (cellule) {
                origines.push({ texte: cellule.textContent, classes: cellule.className });
            });

            function filtrer() {
                // Plusieurs mots valent ET, dans n'importe quel ordre :
                // « dupont mardi » trouve la ligne qui porte les deux, ce qui
                // est la façon dont on cherche quand on ne sait plus le libellé
                // exact.
                var mots = sansAccent(champ.value).split(/\s+/).filter(Boolean);
                var visibles = 0;
                var recettes = 0;
                var depenses = 0;

                lignes.forEach(function (ligne, rang) {
                    var garde = mots.every(function (mot) {
                        return textes[rang].indexOf(mot) !== -1;
                    });
                    ligne.classList.toggle('hors-recherche', !garde);
                    if (!garde) {
                        return;
                    }
                    visibles += 1;
                    var centimes = parseInt(ligne.getAttribute('data-recherche-montant'), 10);
                    if (!isNaN(centimes)) {
                        if (centimes < 0) {
                            depenses -= centimes;
                        } else {
                            recettes += centimes;
                        }
                    }
                });

                // Un groupe sans plus aucune ligne s'efface avec elles : un
                // en-tête de rubrique suivi d'un tableau vide se lit comme un
                // défaut d'affichage, pas comme un résultat de recherche.
                groupes.forEach(function (groupe) {
                    var reste = groupe.querySelectorAll(
                        '[data-recherche-ligne]:not(.hors-recherche)').length;
                    groupe.classList.toggle('hors-recherche', reste === 0);
                });

                // Ce qui ne se recalcule pas s'efface. Un solde d'ouverture ou
                // un total général ne sont pas la somme des lignes affichées :
                // les laisser sous un tableau filtré donnerait une feuille qui
                // ne tombe plus juste, et c'est exactement ce qu'on relit pour
                // vérifier qu'elle tombe juste.
                entiers.forEach(function (element) {
                    element.classList.toggle('hors-recherche', mots.length > 0);
                });

                bloc.classList.toggle('recherche-active', mots.length > 0);
                if (compte) {
                    compte.textContent = mots.length === 0 ? '' : visibles + ' sur ' + lignes.length;
                }
                if (vide) {
                    vide.hidden = visibles !== 0;
                }

                totaux.forEach(function (cellule, rang) {
                    if (mots.length === 0) {
                        cellule.textContent = origines[rang].texte;
                        cellule.className = origines[rang].classes;
                        return;
                    }
                    var calcul = cellule.getAttribute('data-recherche-calcul');
                    if (calcul === 'recettes') {
                        cellule.textContent = montantEnTexte(recettes);
                    } else if (calcul === 'depenses') {
                        cellule.textContent = montantEnTexte(depenses);
                    } else if (calcul === 'solde') {
                        var solde = recettes - depenses;
                        cellule.textContent = montantEnTexte(solde);
                        // La couleur suit le signe, comme le fait le serveur :
                        // un résultat repassé au rouge sans changer de teinte
                        // se lirait encore comme un bénéfice.
                        cellule.classList.toggle('montant-depense', solde < 0);
                        cellule.classList.toggle('montant-recette', solde >= 0);
                    } else if (calcul === 'nombre') {
                        cellule.textContent = visibles;
                    }
                });
            }

            champ.addEventListener('input', filtrer);

            champ.addEventListener('keydown', function (evenement) {
                // Échap vide la barre. C'est le geste attendu, et sur un
                // téléphone le champ n'a pas toujours sa croix.
                if (evenement.key === 'Escape' && champ.value !== '') {
                    evenement.preventDefault();
                    champ.value = '';
                    filtrer();
                }
                // Entrée n'envoie rien : la recherche vit dans la page, et le
                // champ peut se trouver à l'intérieur d'un formulaire dont la
                // validation, elle, n'a rien à voir avec elle.
                if (evenement.key === 'Enter') {
                    evenement.preventDefault();
                }
            });

            // Une passe au chargement, barre vide : elle ne change rien à
            // l'affichage, mais installe l'état de départ — compteur vide,
            // message « aucun résultat » masqué — par le même chemin que le
            // reste, plutôt que de compter sur le gabarit pour l'avoir écrit.
            // (Le champ porte autocomplete="off" : le navigateur ne restitue
            // pas son contenu au retour en arrière.)
            filtrer();
        });
    }

    equiperRecherche();

    // L'IMPRESSION PORTE SUR LA TOTALITÉ, JAMAIS SUR LE FILTRE
    //
    // Une feuille qui ne montrerait que les lignes retenues par une recherche
    // se signerait comme si elle était complète, et le lendemain plus personne
    // ne saurait qu'un filtre était posé. La barre est donc vidée avant
    // l'impression — ce qui rétablit d'un coup les lignes, les totaux et le
    // compteur — puis remise ensuite, pour retrouver l'écran qu'on avait.
    //
    // Les exports .xlsx n'ont pas besoin de cette précaution : ils sont
    // produits par le serveur, qui ne sait rien de ce qui est tapé ici.

    function chaqueChampDeRecherche(action) {
        document.querySelectorAll('[data-recherche-champ]').forEach(action);
    }

    window.addEventListener('beforeprint', function () {
        chaqueChampDeRecherche(function (champ) {
            if (champ.value === '') {
                return;
            }
            champ.setAttribute('data-avant-impression', champ.value);
            champ.value = '';
            champ.dispatchEvent(new Event('input'));
        });
    });

    window.addEventListener('afterprint', function () {
        chaqueChampDeRecherche(function (champ) {
            var garde = champ.getAttribute('data-avant-impression');
            if (garde === null) {
                return;
            }
            champ.value = garde;
            champ.removeAttribute('data-avant-impression');
            champ.dispatchEvent(new Event('input'));
        });
    });
})();
