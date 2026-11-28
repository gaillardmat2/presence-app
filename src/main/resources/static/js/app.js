/* Présences — le peu de JavaScript dont l'application a besoin.
   Tout le fonctionnel passe par des formulaires HTML : l'appel reste utilisable
   même si ce fichier ne se charge pas. */

(function () {
    'use strict';

    // Service worker : coquille hors ligne et cache des ressources statiques.
    if ('serviceWorker' in navigator) {
        window.addEventListener('load', function () {
            navigator.serviceWorker.register('/sw.js').catch(function (error) {
                console.warn('Service worker non enregistré :', error);
            });
        });
    }

    // Les messages de confirmation disparaissent d'eux-mêmes.
    window.setTimeout(function () {
        document.querySelectorAll('.flash-ok').forEach(function (element) {
            element.style.transition = 'opacity .4s';
            element.style.opacity = '0';
            window.setTimeout(function () {
                element.remove();
            }, 400);
        });
    }, 6000);

    // Indicateur discret quand le réseau est absent : l'appel continue,
    // le navigateur rejouera l'envoi au retour de la connexion.
    function updateNetworkBanner() {
        var existing = document.getElementById('offline-banner');
        if (navigator.onLine) {
            if (existing) {
                existing.remove();
            }
            return;
        }
        if (existing) {
            return;
        }
        var banner = document.createElement('div');
        banner.id = 'offline-banner';
        banner.className = 'flash flash-error';
        banner.style.position = 'fixed';
        banner.style.left = '16px';
        banner.style.right = '16px';
        banner.style.bottom = '84px';
        banner.style.zIndex = '30';
        banner.style.margin = '0';
        banner.textContent = 'Hors ligne — vos saisies repartiront au retour du réseau.';
        document.body.appendChild(banner);
    }

    window.addEventListener('online', updateNetworkBanner);
    window.addEventListener('offline', updateNetworkBanner);
    updateNetworkBanner();

    // ------------------------------------------------------ mots de passe
    //
    // Un bouton pour montrer ce que l'on tape. Ajouté ici plutôt que dans
    // chaque gabarit : tout champ de mot de passe, présent ou à venir, en
    // hérite sans qu'on ait à y penser.

    function equiperMotsDePasse() {
        document.querySelectorAll('input[type=password]').forEach(function (champ) {
            if (champ.dataset.revelable) {
                return;
            }
            champ.dataset.revelable = 'oui';

            var enveloppe = document.createElement('div');
            enveloppe.className = 'password-wrap';
            champ.parentNode.insertBefore(enveloppe, champ);
            enveloppe.appendChild(champ);

            var bouton = document.createElement('button');
            bouton.type = 'button';
            bouton.className = 'password-toggle';
            bouton.textContent = 'Afficher';
            bouton.setAttribute('aria-pressed', 'false');
            bouton.setAttribute('aria-label', 'Afficher le mot de passe');

            bouton.addEventListener('click', function () {
                var etaitVisible = champ.type === 'text';
                champ.type = etaitVisible ? 'password' : 'text';
                bouton.textContent = etaitVisible ? 'Afficher' : 'Masquer';
                bouton.setAttribute('aria-pressed', etaitVisible ? 'false' : 'true');
                bouton.setAttribute('aria-label',
                    etaitVisible ? 'Afficher le mot de passe' : 'Masquer le mot de passe');
                champ.focus();
            });

            enveloppe.appendChild(bouton);
        });
    }

    equiperMotsDePasse();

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

    // ------------------------------------------------------------- l'appel
    //
    // Sans ce script, chaque bouton de statut est un envoi : la feuille reste
    // utilisable, simplement plus bavarde. Avec lui, les statuts sont retenus
    // dans la page et partent tous à la validation, en une seule requête.
    //
    // Conséquence assumée, et c'est pourquoi la page le dit : tant qu'on n'a
    // pas validé, rien n'est en base. D'où le garde-fou au départ de la page.

    // Combien de statuts touchés attendent la validation. Renseigné par
    // equiperAppel ; lu par le bandeau « du nouveau », qui doit prévenir avant
    // de proposer un rechargement qui les emporterait.
    var saisieEnAttente = function () {
        return 0;
    };

    var CLASSES = {
        PRESENT: 'on-present',
        ABSENT: 'on-absent',
        LATE: 'on-late',
        EXCUSED: 'on-excused'
    };

    function equiperAppel() {
        var validation = document.getElementById('form-validation');
        var lignes = document.querySelectorAll('form[data-appel]');
        if (!validation || !lignes.length) {
            return;
        }

        var choix = {};
        var envoiEnCours = false;
        var attente = document.getElementById('appel-en-attente');

        function nombreDeChoix() {
            return Object.keys(choix).length;
        }

        saisieEnAttente = nombreDeChoix;

        function annoncer() {
            if (!attente) {
                return;
            }
            var n = nombreDeChoix();
            attente.hidden = n === 0;
            attente.textContent = n === 0 ? '' : (n === 1
                ? '1 saisie en attente — rien n\'est enregistré tant que vous n\'avez pas validé.'
                : n + ' saisies en attente — rien n\'est enregistré tant que vous n\'avez pas validé.');
        }

        // Les compteurs du haut sont calculés par le serveur ; ils doivent
        // maintenant suivre la saisie, sinon ils décriraient la feuille telle
        // qu'elle était à l'ouverture.
        function recompter() {
            var presents = 0;
            var absents = 0;
            var retards = 0;
            document.querySelectorAll('form[data-appel="eleve"]').forEach(function (ligne) {
                if (ligne.querySelector('.on-present')) {
                    presents += 1;
                } else if (ligne.querySelector('.on-late')) {
                    retards += 1;
                } else if (ligne.querySelector('.on-absent') || ligne.querySelector('.on-excused')) {
                    absents += 1;
                }
            });
            ecrire('compte-presents', presents);
            ecrire('compte-absents', absents);
            ecrire('compte-retards', retards);
        }

        function ecrire(id, valeur) {
            var element = document.getElementById(id);
            if (element) {
                element.textContent = valeur;
            }
        }

        lignes.forEach(function (ligne) {
            var cible = ligne.getAttribute('data-cible');
            var cle = ligne.getAttribute('data-appel') + '_' + cible;
            var boutons = ligne.querySelectorAll('button[name=statut]');

            // Le temps presté part avec la validation, comme les statuts : il
            // vit dans le même formulaire, et n'a donc pas à recharger la page.
            // Deux champs à l'écran, une seule valeur envoyée : le serveur
            // stocke des minutes, l'utilisateur pense en heures et minutes.
            // Heures écrites + absent ⇒ présent (même règle que le serveur).
            var heures = ligne.querySelector('input[name=dureeHeures]');
            var minutes = ligne.querySelector('input[name=dureeMinutes]');

            function appliquerPresentSiHeures(totalMinutes) {
                if (!(totalMinutes > 0)) {
                    return;
                }
                choix[cle] = 'PRESENT';
                boutons.forEach(function (autre) {
                    autre.classList.remove('on-present', 'on-absent', 'on-late', 'on-excused');
                });
                var present = ligne.querySelector('button[value=PRESENT]');
                if (present) {
                    present.classList.add('on-present');
                }
                recompter();
            }

            function totalDuree() {
                if (!heures || !minutes) {
                    return 0;
                }
                if (heures.value === '' && minutes.value === '') {
                    return 0;
                }
                return (parseInt(heures.value, 10) || 0) * 60
                    + (parseInt(minutes.value, 10) || 0);
            }

            if (heures && minutes) {
                var noterTemps = function () {
                    if (heures.value === '' && minutes.value === '') {
                        delete choix['duree_' + cible];
                    } else {
                        var total = totalDuree();
                        choix['duree_' + cible] = String(total);
                        appliquerPresentSiHeures(total);
                    }
                    annoncer();
                };
                heures.addEventListener('input', noterTemps);
                minutes.addEventListener('input', noterTemps);
            }

            boutons.forEach(function (bouton) {
                bouton.type = 'button';
                bouton.addEventListener('click', function () {
                    var valeur = bouton.value;
                    // Heures déjà saisies : « Absent » rebascule sur Présent.
                    if (valeur === 'ABSENT' && totalDuree() > 0) {
                        valeur = 'PRESENT';
                    }
                    choix[cle] = valeur;
                    boutons.forEach(function (autre) {
                        autre.classList.remove('on-present', 'on-absent', 'on-late', 'on-excused');
                    });
                    var cibleBouton = valeur === bouton.value
                        ? bouton
                        : ligne.querySelector('button[value="' + valeur + '"]');
                    if (cibleBouton && CLASSES[valeur]) {
                        cibleBouton.classList.add(CLASSES[valeur]);
                    }
                    annoncer();
                    recompter();
                });
            });
        });

        validation.addEventListener('submit', function () {
            Object.keys(choix).forEach(function (cle) {
                var champ = document.createElement('input');
                champ.type = 'hidden';
                champ.name = cle;
                champ.value = choix[cle];
                validation.appendChild(champ);
            });
            envoiEnCours = true;
        });

        // Quitter la page emporterait la saisie. Le navigateur affiche son
        // propre message ; le nôtre ne servirait qu'à être ignoré.
        window.addEventListener('beforeunload', function (evenement) {
            if (envoiEnCours || nombreDeChoix() === 0) {
                return;
            }
            evenement.preventDefault();
            evenement.returnValue = '';
        });

        annoncer();
    }

    equiperAppel();

    // --------------------------------------------------- grade d'un eleve
    //
    // La liste des ceintures contient les deux cursus, en deux groupes. Choisir
    // un cursus ne garde que le sien : c'est un confort de lecture, plus une
    // règle — le serveur déduit désormais le cursus de la ceinture reçue.
    //
    // AUCUN cursus choisi montre donc TOUT, et non plus rien. La règle
    // précédente disait « visible seulement si le cursus est choisi ET
    // correspond » : sur une fiche sans grade — le cas de tous les moniteurs
    // dont on n'a jamais saisi la ceinture — elle masquait les deux groupes, et
    // la liste « Ceinture » n'offrait plus que « Aucune ». L'écran semblait en
    // panne alors qu'il attendait un choix dans une liste d'à côté.
    //
    // Changer de cursus vide la sélection, et c'est voulu : les deux
    // progressions n'ont pas d'équivalence, et convertir à la place du
    // professeur se tromperait sans que personne ne le voie. L'ancienne
    // ceinture est rappelée sous le champ, pour mémoire.

    function equiperGrade() {
        var categorie = document.querySelector('select[data-grade=categorie]');
        var ceinture = document.querySelector('select[data-grade=ceinture]');
        if (!categorie || !ceinture) {
            return;
        }
        var rappel = document.querySelector('[data-grade=rappel]');
        var groupes = ceinture.querySelectorAll('optgroup[data-grade-groupe]');
        var depart = ceinture.value;
        var libelleDepart = ceinture.options[ceinture.selectedIndex]
            ? ceinture.options[ceinture.selectedIndex].textContent : '';

        function filtrer(premierAffichage) {
            var choisi = categorie.value;
            groupes.forEach(function (groupe) {
                var visible = choisi === '' || groupe.getAttribute('data-grade-groupe') === choisi;
                groupe.hidden = !visible;
                groupe.disabled = !visible;
            });

            var actuel = ceinture.options[ceinture.selectedIndex];
            var parent = actuel ? actuel.parentElement : null;
            var horsCursus = parent && parent.tagName === 'OPTGROUP' && parent.disabled;

            if (horsCursus) {
                ceinture.value = '';
            }
            if (rappel) {
                if (!premierAffichage && depart && ceinture.value === '' && libelleDepart) {
                    rappel.textContent = 'Ancienne ceinture : ' + libelleDepart
                        + '. Choisissez le grade atteint dans le nouveau cursus.';
                } else if (categorie.value === '') {
                    rappel.textContent = 'Les deux cursus sont proposés. '
                        + 'Le cursus se déduit de la ceinture choisie.';
                } else {
                    rappel.textContent = '';
                }
            }
        }

        categorie.addEventListener('change', function () { filtrer(false); });
        filtrer(true);
    }

    equiperGrade();

    // ------------------------------------------- plafond de cases a cocher
    //
    // Un groupe s'entraine au plus deux jours. Le serveur le verifie et le dit,
    // mais decouvrir la borne APRES avoir rempli la fiche et clique, c'est la
    // decouvrir trop tard. Les cases restantes se desactivent donc des que le
    // plafond est atteint, et une phrase apparait pour expliquer pourquoi elles
    // ne repondent plus — une case grisee sans raison est pire qu'un refus.
    //
    // Rien n'est retire de l'envoi : desactiver une case NON COCHEE ne change
    // pas ce qui part. Les cases cochees, elles, restent actives, sans quoi on
    // ne pourrait plus revenir sur son choix.

    function equiperPlafondJours() {
        document.querySelectorAll('[data-max-jours]').forEach(function (bloc) {
            var plafond = parseInt(bloc.getAttribute('data-max-jours'), 10);
            if (!plafond || plafond < 1) {
                return;
            }
            var cases = bloc.querySelectorAll('input[type=checkbox]');
            if (!cases.length) {
                return;
            }
            var message = bloc.querySelector('[data-max-jours-message]');

            var ajuster = function () {
                var coches = 0;
                cases.forEach(function (c) { if (c.checked) { coches += 1; } });
                var atteint = coches >= plafond;
                cases.forEach(function (c) { c.disabled = atteint && !c.checked; });
                if (message) { message.hidden = !atteint; }
            };

            cases.forEach(function (c) { c.addEventListener('change', ajuster); });
            ajuster();
        });
    }

    equiperPlafondJours();

    // ------------------------- les horaires propres a un jour
    //
    // La fiche groupe rend une ligne d'horaire par jour de la semaine, et le
    // serveur ne retient que celles des jours coches. Sans JavaScript, les sept
    // lignes restent visibles : c'est un peu long mais parfaitement utilisable,
    // et rien ne s'ecrit de travers. Avec, on ne montre que les jours du groupe.
    //
    // Le marqueur est un attribut FIXE et les valeurs vivent ailleurs : un
    // attribut qui sert de marqueur et porte en meme temps une valeur posee par
    // Thymeleaf disparait des que cette valeur est nulle, et la fonction cesse
    // de s'activer en silence. La lecon a deja coute une fonctionnalite entiere.
    function equiperHorairesParJour() {
        document.querySelectorAll('[data-horaires-jours]').forEach(function (bloc) {
            var lignes = bloc.querySelectorAll('[data-jour-horaire]');
            if (!lignes.length) {
                return;
            }
            // Les cases a cocher vivent dans le bloc voisin, pas dans celui-ci.
            var cases = document.querySelectorAll('.jours-choix input[type=checkbox][name=days]');
            if (!cases.length) {
                return;
            }

            var ajuster = function () {
                var choisis = {};
                cases.forEach(function (c) { if (c.checked) { choisis[c.value] = true; } });
                lignes.forEach(function (ligne) {
                    var visible = !!choisis[ligne.getAttribute('data-jour-nom')];
                    ligne.classList.toggle('jour-horaire-masque', !visible);
                });
            };

            cases.forEach(function (c) { c.addEventListener('change', ajuster); });
            ajuster();
        });
    }

    equiperHorairesParJour();

    // ------------------------------- la ligne du plan comptable
    //
    // Les huit rubriques du modele belge sont imposees, et trop larges pour
    // decrire une depense : « Services et biens divers » ne dit pas si c'est la
    // salle, la banque ou le site internet. Le detail vivait donc dans le
    // libelle, un champ libre — ou l'on ecrit « t-shirts », puis « T-Shirt »,
    // puis « tshirts club », et ou trois lignes finissent par dire la meme
    // chose sans se regrouper nulle part.
    //
    // La liste « Ligne du plan comptable » propose les lignes que le club
    // emploie deja. Chacune sait sa rubrique : la choisir positionne la
    // rubrique legale ET remplit le libelle. Ce n'est qu'un raccourci — les
    // deux champs restent modifiables juste en dessous.
    //
    // Sans script, la liste ne fait rien et les deux champs se remplissent a la
    // main, comme avant. Rien ne depend d'elle.

    function equiperLigneDuPlan() {
        var plan = document.querySelector('[data-plan-ligne]');
        var champ = document.querySelector('[data-libelles]');
        var rubrique = document.getElementById('category');
        if (!plan || !champ || !rubrique) {
            return;
        }

        // L'autocompletion a la frappe, en plus : elle suit la rubrique.
        var suivreListe = function () {
            var liste = document.getElementById('libelles-' + rubrique.value);
            if (liste) {
                champ.setAttribute('list', liste.id);
            } else {
                champ.removeAttribute('list');
            }
        };

        plan.addEventListener('change', function () {
            var choisi = plan.options[plan.selectedIndex];
            var categorie = choisi ? choisi.getAttribute('data-categorie') : null;
            if (!categorie) {
                return;
            }

            // LE SENS D'ABORD, et c'est ce qui manquait.
            //
            // Le serveur refuse une rubrique qui ne correspond pas au sens du
            // mouvement — « La rubrique ne correspond pas au sens ». Choisir une
            // ligne de depense sur un mouvement reste « Recette » posait donc
            // une rubrique de depense a cote d'un sens de recette, et
            // l'enregistrement echouait. Rien n'arrivait en base, et l'ecran ne
            // disait pas pourquoi.
            //
            // Une ligne du plan sait de quel cote elle est : on pose le sens
            // avec elle, et le couple reste coherent.
            var sens = choisi.getAttribute('data-sens');
            if (sens) {
                var boutons = document.querySelectorAll('input[type="radio"][name="direction"]');
                Array.prototype.forEach.call(boutons, function (bouton) {
                    if (bouton.value === sens && !bouton.checked) {
                        bouton.checked = true;
                        bouton.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                });
            }

            rubrique.value = categorie;

            // Le libelle n'est rempli que s'il est vide.
            //
            // Il l'ecrasait, et c'etait une perte : sur une ligne venue de la
            // banque, le libelle porte le recit de l'operation — « Virement
            // SEPA Vers: FFFKAMA ... » — et la ligne du plan est desormais
            // rangee a part, dans son propre champ. Ecraser l'un avec l'autre
            // revenait a remplacer ce qui s'est passe par la case ou on l'a
            // range. Sur une saisie a la main, le champ est vide et le
            // raccourci rend toujours service.
            if (!champ.value.trim()) {
                champ.value = plan.value;
            }

            // Les autres scripts et la validation du navigateur ecoutent
            // « change » et « input » : une valeur posee par programme ne les
            // emet pas d'elle-meme.
            rubrique.dispatchEvent(new Event('change', { bubbles: true }));
            champ.dispatchEvent(new Event('input', { bubbles: true }));
        });

        // Le meme libelle existe des deux cotes du plan : « T-SHIRT » est une
        // recette (vente) et une depense (achat), « Souper club » aussi. Deux
        // options portent donc la meme valeur, et le navigateur retient la
        // derniere que Thymeleaf a marquee selectionnee — pas forcement celle
        // de la rubrique du mouvement. On choisit ici sur le COUPLE
        // (libelle, rubrique), qui lui est unique.
        var voulu = plan.getAttribute('data-plan-choisi');
        if (voulu) {
            for (var i = 0; i < plan.options.length; i++) {
                var option = plan.options[i];
                if (option.value === voulu
                        && option.getAttribute('data-categorie') === rubrique.value) {
                    plan.selectedIndex = i;
                    break;
                }
            }
        }

        rubrique.addEventListener('change', suivreListe);
        suivreListe();
    }

    equiperLigneDuPlan();

    // ------------------------------------------- apercu d'une photo choisie
    //
    // Choisir un fichier ne montrait rien : le cadre gardait les initiales
    // jusqu'a l'enregistrement, et on ne savait pas si le bon fichier avait ete
    // pris — ni, sur telephone, si la photo etait a l'endroit. L'apercu se
    // fabrique ici, sans aucun aller-retour serveur : le fichier est deja dans
    // le navigateur.
    //
    // Rien n'est envoye tant qu'on n'enregistre pas. Sans script, le formulaire
    // marche exactement comme avant.

    function equiperApercuPhoto() {
        var champs = document.querySelectorAll('input[type="file"][data-apercu]');
        Array.prototype.forEach.call(champs, function (champ) {
            var cadre = document.querySelector(champ.getAttribute('data-apercu'));
            if (!cadre || typeof FileReader === 'undefined') {
                return;
            }

            champ.addEventListener('change', function () {
                var fichier = champ.files && champ.files[0];
                if (!fichier || fichier.type.indexOf('image/') !== 0) {
                    return;
                }
                var lecteur = new FileReader();
                lecteur.onload = function () {
                    // Le cadre contient soit une image deja la, soit les
                    // initiales. On remplace son contenu par l'image choisie et
                    // on annonce que c'est un apercu : une photo qui apparait
                    // sans un mot laisse croire qu'elle est deja enregistree.
                    var image = cadre.querySelector('img');
                    if (!image) {
                        cadre.innerHTML = '';
                        image = document.createElement('img');
                        cadre.appendChild(image);
                    }
                    image.src = lecteur.result;
                    image.alt = 'Aperçu de la photo choisie';
                    cadre.classList.add('photo-apercu');

                    var note = cadre.parentNode.querySelector('[data-apercu-note]');
                    if (note) {
                        note.hidden = false;
                    }
                };
                lecteur.readAsDataURL(fichier);
            });
        });
    }

    equiperApercuPhoto();

    // --------------------------------- recharger au retour en arriere
    //
    // Le navigateur garde la page entiere en memoire quand on la quitte, et la
    // restitue telle quelle au bouton « precedent » — sans rien redemander au
    // serveur. C'est voulu et c'est rapide, mais sur un ecran comptable c'est
    // trompeur : on reclasse un mouvement, on revient en arriere, et le livre
    // montre encore l'ancienne rubrique. Les corrections ont l'air de ne pas
    // avoir ete prises alors qu'elles sont bien enregistrees.
    //
    // « persisted » ne vaut vrai QUE dans ce cas-la : une navigation normale ne
    // declenche donc aucun rechargement, et il n'y a pas de boucle possible.
    // Les ecrans concernes le declarent eux-memes — le livre, l'etat annuel,
    // les comptes — plutot que d'imposer la regle a toute l'application.

    function equiperRetourEnArriere() {
        if (!document.querySelector('[data-rafraichir-au-retour]')) {
            return;
        }
        window.addEventListener('pageshow', function (evenement) {
            if (!evenement.persisted) {
                return;
            }
            // Le navigateur savait restituer la position ; recharger l'efface.
            // On la retient donc juste avant, et on la repose apres — sinon on
            // gagne des donnees fraiches et on perd sa place, ce qui sur une
            // liste de cinq cents lignes n'est pas un bon echange.
            try {
                window.sessionStorage.setItem('presences:defilement', JSON.stringify({
                    page: window.location.pathname + window.location.search,
                    y: window.scrollY || window.pageYOffset || 0
                }));
            } catch (erreur) {
                // Stockage refuse : on rechargera simplement en haut de page.
            }
            window.location.reload();
        });
    }

    equiperRetourEnArriere();

    // ------------------------------- revenir la ou on etait parti
    //
    // On clique « Modifier » sur la quarantieme ligne du livre, on corrige, on
    // revient — et la page s'ouvre en haut. Il faut retrouver ou l'on en etait
    // dans une liste de cinq cents lignes, a chaque correction. Sur un livre
    // qu'on reclasse ligne par ligne, c'est la manipulation la plus penible de
    // l'application.
    //
    // Le rechargement au retour en arriere, ajoute juste avant, rendait meme la
    // chose pire : le navigateur savait restituer la position, et recharger
    // l'efface. Les deux vont donc ensemble — on recharge pour avoir des
    // donnees fraiches, et on rend la position nous-memes.
    //
    // COMMENT : au clic sur un lien, on retient QUEL lien et DEPUIS QUELLE
    // page. Au chargement suivant de cette meme page, on retrouve le lien par
    // son adresse — unique, puisqu'elle porte l'identifiant du mouvement — on
    // lui donne le focus et on le ramene au centre de l'ecran.
    //
    // La memoire est a usage unique : sans cela, revenir au livre trois jours
    // plus tard sauterait encore a cette ligne, ce que personne ne demande.
    // Elle vit dans sessionStorage, qui peut etre refuse — navigation privee,
    // donnees de site bloquees. Tout est donc sous try, et l'absence de memoire
    // ne fait que rendre le comportement d'avant.

    function equiperRetourAuPointDeDepart() {
        var CLE = 'presences:retour';
        var ici = window.location.pathname + window.location.search;

        function lire() {
            try {
                return JSON.parse(window.sessionStorage.getItem(CLE) || 'null');
            } catch (erreur) {
                return null;
            }
        }

        function ecrire(valeur) {
            try {
                if (valeur) {
                    window.sessionStorage.setItem(CLE, JSON.stringify(valeur));
                } else {
                    window.sessionStorage.removeItem(CLE);
                }
            } catch (erreur) {
                // Stockage refuse : on se passe de la memoire, sans rien casser.
            }
        }

        // En phase de capture : un clic sur « Modifier » peut etre intercepte
        // plus bas par une confirmation, et on veut avoir retenu la cible
        // meme si la navigation est finalement annulee — au pire la memoire
        // ne sert pas.
        document.addEventListener('click', function (evenement) {
            var cible = evenement.target;
            var lien = cible && cible.closest ? cible.closest('a[href]') : null;
            if (!lien) {
                return;
            }
            var href = lien.getAttribute('href');
            if (!href
                    || href.charAt(0) === '#'
                    || lien.hasAttribute('download')
                    || lien.getAttribute('target') === '_blank'
                    || /^(mailto:|tel:|javascript:)/i.test(href)) {
                return;
            }
            ecrire({ page: ici, cible: href });
        }, true);

        // A defaut de lien a retrouver, la position d'avant le rechargement.
        // Moins precis qu'un lien, et bien mieux que le haut de la page.
        function reposerLeDefilement() {
            try {
                var garde = JSON.parse(
                        window.sessionStorage.getItem('presences:defilement') || 'null');
                window.sessionStorage.removeItem('presences:defilement');
                if (garde && garde.page === ici && garde.y > 0) {
                    window.scrollTo(0, garde.y);
                }
            } catch (erreur) {
                // Stockage refuse : rien a reposer.
            }
        }

        var memoire = lire();
        if (!memoire || memoire.page !== ici) {
            reposerLeDefilement();
            return;
        }
        ecrire(null);

        var lien = document.querySelector('a[href="' + memoire.cible.replace(/"/g, '\\"') + '"]');
        if (!lien) {
            reposerLeDefilement();
            return;
        }

        try {
            lien.focus({ preventScroll: true });
        } catch (erreur) {
            lien.focus();
        }

        var doux = !(window.matchMedia
                && window.matchMedia('(prefers-reduced-motion: reduce)').matches);
        lien.scrollIntoView({ block: 'center', behavior: doux ? 'smooth' : 'auto' });

        // Le focus seul ne se voit pas sur un lien atteint par programme : le
        // navigateur reserve son cadre au clavier. On marque donc la ligne, le
        // temps de la retrouver des yeux.
        lien.classList.add('retour-cible');
        window.setTimeout(function () {
            lien.classList.remove('retour-cible');
        }, 2400);
    }

    equiperRetourAuPointDeDepart();

    // ------------------------------------------- confirmations a recopier
    //
    // Les operations destructrices demandent de recopier un mot. Laissé au
    // seul attribut « required », un champ vide fait échouer l'envoi par une
    // bulle native minuscule, et le bouton paraît simplement inerte — on croit
    // alors que la fonctionnalité ne marche pas. Le bouton dit donc lui-même
    // où l'on en est, et la phrase sous le champ avec lui.

    function equiperConfirmations() {
        document.querySelectorAll('form[data-mot]').forEach(function (formulaire) {
            var attendu = (formulaire.getAttribute('data-mot') || '').trim().toUpperCase();
            var champ = formulaire.querySelector('input[name=confirmation]');
            var bouton = formulaire.querySelector('button[type=submit]');
            if (!attendu || !champ || !bouton) {
                return;
            }

            var etat = formulaire.querySelector('[data-role=etat-confirmation]');
            var phraseInitiale = etat ? etat.textContent : '';
            var libelleInitial = bouton.textContent;

            function verifier() {
                var correspond = champ.value.trim().toUpperCase() === attendu;
                bouton.disabled = !correspond;
                bouton.textContent = correspond ? libelleInitial : 'RECOPIEZ ' + attendu;
                if (etat) {
                    etat.textContent = correspond
                        ? phraseInitiale
                        : 'Le bouton restera inactif tant que le mot ne sera pas recopié exactement.';
                }
            }

            champ.addEventListener('input', verifier);
            verifier();
        });
    }

    equiperConfirmations();

    // ------------------------------------------ confirmations sans dialogue
    //
    // Les actions destructrices passaient par confirm(). Un navigateur peut
    // refuser d'afficher ces boites — l'utilisateur a coche « empecher cette
    // page de creer des boites de dialogue », la page est installee, ou le
    // moteur les ignore — et confirm() renvoie alors false sans rien montrer.
    // Le formulaire n'est jamais envoye, le bouton parait mort, et rien
    // n'explique pourquoi. La confirmation vit donc dans la page : premier
    // clic, le bouton demande confirmation ; deuxieme clic, il part.
    //
    // Sans JavaScript, le premier clic envoie directement : c'est le
    // comportement d'avant confirm(), et il reste sur.

    function equiperActionsSensibles() {
        // Les blocs de questions d'un sondage : ajouter, retirer, renumeroter.
        //
        // La renumerotation n'est pas cosmetique. « Obligatoire » transmet le
        // RANG du bloc et non un booleen — une case non cochee n'est pas
        // envoyee — donc un rang faux rendrait obligatoire la mauvaise
        // question. Elle se refait donc apres chaque ajout et chaque retrait.
        document.querySelectorAll('[data-questions-liste]').forEach(function (liste) {
            var modele = liste.querySelector('[data-question-bloc]');
            if (!modele) { return; }

            var renumeroter = function () {
                var blocs = liste.querySelectorAll('[data-question-bloc]');
                blocs.forEach(function (bloc, i) {
                    bloc.setAttribute('data-rang', i);
                    var numero = bloc.querySelector('[data-question-numero]');
                    if (numero) { numero.textContent = i + 1; }
                    var obligatoire = bloc.querySelector('[data-obligatoire]');
                    if (obligatoire) { obligatoire.value = i; }
                    var retirer = bloc.querySelector('[data-retirer-question]');
                    // Le dernier bloc ne se retire pas : un formulaire sans
                    // aucun bloc n'offrirait plus rien a remplir.
                    if (retirer) { retirer.hidden = blocs.length < 2; }
                });
            };

            // Les propositions n'ont de sens que pour les questions a choix.
            var suivreLeType = function (bloc) {
                var type = bloc.querySelector('[data-type-question]');
                var propositions = bloc.querySelector('[data-propositions]');
                if (!type || !propositions) { return; }
                var ajuster = function () {
                    var v = type.value;
                    propositions.hidden = !(v === 'CHOIX_UNIQUE' || v === 'CHOIX_MULTIPLE'
                        || v === 'LISTE');
                };
                type.addEventListener('change', ajuster);
                ajuster();
            };

            liste.addEventListener('click', function (evenement) {
                var bouton = evenement.target.closest('[data-retirer-question]');
                if (!bouton) { return; }
                var bloc = bouton.closest('[data-question-bloc]');
                if (bloc && liste.querySelectorAll('[data-question-bloc]').length > 1) {
                    bloc.remove();
                    renumeroter();
                }
            });

            document.querySelectorAll('[data-ajouter-question]').forEach(function (bouton) {
                bouton.addEventListener('click', function () {
                    if (!liste.contains(bouton) && bouton.closest('form') !== liste.closest('form')) {
                        return;
                    }
                    var copie = modele.cloneNode(true);
                    copie.querySelectorAll('input, textarea').forEach(function (champ) {
                        if (champ.type === 'checkbox') { champ.checked = false; }
                        else { champ.value = ''; }
                    });
                    liste.appendChild(copie);
                    suivreLeType(copie);
                    renumeroter();
                    var premier = copie.querySelector('input[name="intitule"]');
                    if (premier) { premier.focus(); }
                });
            });

            liste.querySelectorAll('[data-question-bloc]').forEach(suivreLeType);
            renumeroter();
        });

        // Copier un lien. Le presse-papiers moderne n'existe qu'en HTTPS ; on
        // garde donc la selection du champ comme repli, qui marche partout et
        // laisse la personne finir au clavier plutot que de ne rien obtenir.
        document.querySelectorAll('[data-copier]').forEach(function (bouton) {
            bouton.addEventListener('click', function () {
                var champ = document.querySelector(bouton.getAttribute('data-copier'));
                if (!champ) { return; }
                champ.focus();
                champ.select();
                var dire = function (mot) {
                    var avant = bouton.textContent;
                    bouton.textContent = mot;
                    setTimeout(function () { bouton.textContent = avant; }, 1600);
                };
                if (navigator.clipboard && navigator.clipboard.writeText) {
                    navigator.clipboard.writeText(champ.value).then(
                        function () { dire('Copié'); },
                        function () { dire('Ctrl+C'); });
                } else {
                    dire('Ctrl+C');
                }
            });
        });

        document.querySelectorAll('form[data-confirmer]').forEach(function (formulaire) {
            var bouton = formulaire.querySelector('button[type=submit]');
            if (!bouton) {
                return;
            }

            var question = formulaire.getAttribute('data-confirmer') || 'Confirmer cette action ?';
            var libelle = bouton.textContent;
            var classes = bouton.className;
            var arme = false;
            var minuteur = null;

            var note = document.createElement('span');
            note.className = 'confirm-note';
            note.hidden = true;
            note.textContent = question;
            formulaire.appendChild(note);

            function desarmer() {
                arme = false;
                window.clearTimeout(minuteur);
                bouton.textContent = libelle;
                bouton.className = classes;
                note.hidden = true;
            }

            formulaire.addEventListener('submit', function (evenement) {
                if (arme) {
                    return;
                }
                evenement.preventDefault();
                arme = true;

                bouton.textContent = 'CONFIRMER';
                bouton.className = classes
                    .replace(/\bbtn-accent\b|\bbtn-outline\b|\bbtn-ghost\b/g, '')
                    .trim() + ' btn-danger';
                note.hidden = false;

                // Une demande de confirmation qui reste armee indefiniment
                // finit par etre confirmee par megarde, longtemps apres.
                minuteur = window.setTimeout(desarmer, 8000);
            });
        });
    }

    equiperActionsSensibles();

    // -------------------------------------------------- feuille partagee
    //
    // Deux moniteurs peuvent tenir la meme feuille en meme temps, chacun sur
    // son telephone. Celui qui a ouvert la page en premier travaillerait sur un
    // etat perime sans le savoir. La page compare son empreinte a celle du
    // serveur et le signale — sans recharger d'elle-meme, ce qui emporterait
    // les statuts touches et non encore valides.

    var INTERVALLE_ACTIVITE = 20000;

    function surveillerActivite() {
        var repere = document.getElementById('appel-activite');
        var bandeau = document.getElementById('appel-nouveau');
        var bouton = document.getElementById('appel-recharger');
        var texte = document.getElementById('appel-nouveau-texte');
        if (!repere || !bandeau || !bouton) {
            return;
        }

        var empreinte = repere.getAttribute('data-empreinte') || '';
        var url = window.location.pathname + '/activite' + window.location.search;
        var signale = false;

        bouton.addEventListener('click', function () {
            window.location.reload();
        });

        function verifier() {
            // Inutile d'interroger le serveur quand l'ecran est eteint ou que
            // l'onglet est en arriere-plan : au dojo, la connexion est comptee.
            if (signale || document.hidden || !navigator.onLine) {
                return;
            }
            window.fetch(url, { headers: { 'Accept': 'application/json' } })
                .then(function (reponse) {
                    return reponse.ok ? reponse.json() : null;
                })
                .then(function (donnees) {
                    if (!donnees || donnees.empreinte === empreinte) {
                        return;
                    }
                    signale = true;
                    if (texte && saisieEnAttente() > 0) {
                        texte.textContent = 'Un autre moniteur a modifié cette feuille depuis '
                            + 'que vous l\'avez ouverte. Recharger effacerait vos saisies non '
                            + 'validées : validez d\'abord, ou rechargez en connaissance de cause.';
                    }
                    bandeau.hidden = false;
                })
                .catch(function () {
                    // Reseau absent ou reponse illisible : on retentera.
                });
        }

        window.setInterval(verifier, INTERVALLE_ACTIVITE);
        document.addEventListener('visibilitychange', function () {
            if (!document.hidden) {
                verifier();
            }
        });
    }

    surveillerActivite();

    // ------------------------------------------ ecrans partages (auto)
    //
    // Listes eleves, fiches, resultats de sondage : pas de saisie locale a
    // proteger, donc un rechargement automatique quand l'empreinte change.
    // Une seule fois par cycle de page — pas de boucle : apres reload, la
    // nouvelle empreinte devient la reference.

    function surveillerPagesPartagees() {
        var page = document.querySelector('[data-live-url][data-live-empreinte]');
        if (!page) {
            return;
        }
        var url = page.getAttribute('data-live-url');
        var empreinte = page.getAttribute('data-live-empreinte') || '';
        var auto = page.getAttribute('data-live-auto') === 'oui';
        if (!url || !empreinte) {
            return;
        }
        var enCours = false;

        function verifier() {
            if (enCours || document.hidden || !navigator.onLine) {
                return;
            }
            window.fetch(url, { headers: { 'Accept': 'application/json' } })
                .then(function (reponse) {
                    return reponse.ok ? reponse.json() : null;
                })
                .then(function (donnees) {
                    if (!donnees || donnees.empreinte === empreinte) {
                        return;
                    }
                    enCours = true;
                    if (auto) {
                        window.location.reload();
                    }
                })
                .catch(function () {
                    // Reseau absent : on retentera.
                });
        }

        window.setInterval(verifier, INTERVALLE_ACTIVITE);
        document.addEventListener('visibilitychange', function () {
            if (!document.hidden) {
                verifier();
            }
        });
    }

    surveillerPagesPartagees();

    // ------------------------------------------ anti double envoi
    //
    // Un double-clic (ou Entree repete) sur un bouton d'enregistrement envoie
    // deux POST. Le second cree parfois une seconde ligne — surtout sur les
    // sondages. Des le premier submit reel (pas une confirmation interceptee),
    // on bloque le formulaire et ses boutons.

    function equiperAntiDoubleEnvoi() {
        document.querySelectorAll('form').forEach(function (formulaire) {
            if (formulaire.getAttribute('method')
                    && formulaire.getAttribute('method').toLowerCase() !== 'post') {
                return;
            }
            // Les selecteurs qui changent de filtre ne sont pas des creations.
            if (formulaire.querySelector('select[onchange*="submit"]')
                    && !formulaire.querySelector('button[type=submit], input[type=submit]')) {
                return;
            }
            formulaire.addEventListener('submit', function (evenement) {
                if (evenement.defaultPrevented) {
                    return;
                }
                if (formulaire.dataset.envoi === '1') {
                    evenement.preventDefault();
                    return;
                }
                formulaire.dataset.envoi = '1';

                // Un bouton disabled n'est plus un « successful control » : son
                // name=value disparait du POST. Or la bascule de module (accueil
                // et barre de contexte) n'envoie le module QUE via le bouton
                // clique — sans lui, POST /module repond 400. On recopie donc
                // le submitter en champ cache avant de verrouiller les boutons.
                var soumis = evenement.submitter;
                if (!soumis && document.activeElement
                        && document.activeElement.form === formulaire
                        && document.activeElement.name
                        && (document.activeElement.type === 'submit'
                            || document.activeElement.type === 'image')) {
                    soumis = document.activeElement;
                }
                if (soumis && soumis.name && !soumis.disabled) {
                    var miroir = document.createElement('input');
                    miroir.type = 'hidden';
                    miroir.name = soumis.name;
                    miroir.value = soumis.value;
                    formulaire.appendChild(miroir);
                }

                formulaire.querySelectorAll('button[type=submit], input[type=submit]').forEach(
                    function (bouton) {
                        bouton.disabled = true;
                    });
            });
        });
    }

    equiperAntiDoubleEnvoi();

    // -------------------------------------- bascule de module et saisie en cours
    //
    // Le bouton de bascule de l'en-tête est une navigation : il emporte ce qui
    // n'est pas encore parti en base. Sur la feuille d'appel c'est tout
    // l'appel, puisque les statuts vivent dans la page jusqu'à la validation ;
    // sur un mouvement comptable, c'est la ligne en cours de frappe.
    //
    // On enregistre donc AVANT de basculer, et l'enregistrement passe par le
    // formulaire lui-même : c'est lui qui sait ce qu'il contient. Le module
    // demandé voyage dans un champ caché, et le serveur bascule une fois la
    // sauvegarde faite.
    //
    // Sans script, les boutons restent de simples envois : la bascule a lieu
    // immédiatement, et le garde-fou « beforeunload » de la feuille d'appel
    // prévient comme avant. Moins confortable, jamais silencieux.

    function equiperBasculeModule() {
        var bascule = document.querySelector('form.module-switch');
        if (!bascule) {
            return;
        }

        var saisie = document.querySelector('form[data-saisie-en-cours]');
        var champModule = saisie ? saisie.querySelector('[data-module-cible]') : null;

        // Le formulaire porte-t-il vraiment quelque chose ? Sur la feuille
        // d'appel, la question a déjà sa réponse — le compteur de saisies en
        // attente. Ailleurs, on observe la frappe : un formulaire jamais
        // touché ne mérite pas de retenir la bascule.
        var touche = false;
        if (saisie) {
            saisie.addEventListener('input', function () { touche = true; });
            saisie.addEventListener('change', function () { touche = true; });
        }

        function enCours() {
            if (!saisie || !champModule) {
                return false;
            }
            if (saisie.id === 'form-validation') {
                return saisieEnAttente() > 0;
            }
            return touche;
        }

        bascule.querySelectorAll('button[name=module]').forEach(function (bouton) {
            bouton.addEventListener('click', function (evenement) {
                // Deja sur ce module : rester sur la page. Sans cela, recliquer
                // « Presences » depuis l'admin (ou l'appel) renvoyait un POST
                // inutile — et, avant le correctif anti-double-envoi, un 400.
                if (bouton.classList.contains('active')) {
                    evenement.preventDefault();
                    return;
                }

                // requestSubmit déclenche l'évènement « submit » ; submit() ne
                // le déclenche pas, et la feuille d'appel y perdrait ses
                // statuts, qui sont justement ajoutés à ce moment-là. Sans
                // requestSubmit on ne détourne donc rien : la bascule a lieu
                // normalement, et le garde-fou du navigateur prévient.
                if (!enCours() || typeof saisie.requestSubmit !== 'function') {
                    return;
                }
                evenement.preventDefault();

                champModule.value = bouton.value;

                // La feuille d'appel s'envoie ailleurs que d'habitude :
                // enregistrer n'est pas valider, et le bouton de navigation
                // n'a pas à valider un appel à la place du moniteur.
                var ailleurs = saisie.getAttribute('data-action-enregistrer');
                if (ailleurs) {
                    saisie.setAttribute('action', ailleurs);
                }

                saisie.requestSubmit();
            });
        });
    }

    equiperBasculeModule();

    // ------------------------------------------- lecture d'une piece justificative
    //
    // Le fichier choisi part au serveur, qui le fait lire par l'API Claude et
    // rend une proposition. Elle REMPLIT le formulaire, elle ne l'enregistre
    // pas : la personne relit, corrige, puis valide. Une facture mal lue et
    // acceptee en silence se decouvrirait au controle, un an plus tard, sans
    // que personne se souvienne d'ou vient l'erreur.
    //
    // Le bouton est masque dans le gabarit et revele ici : sans script il ne
    // menerait nulle part, et un bouton qui ne fait rien est pire qu'absent.
    //
    // Les champs deja remplis a la main ne sont jamais ecrases. Ce que la
    // lecture a rempli est signale, pour qu'on sache quoi relire.

    function equiperLecturePiece() {
        var bouton = document.querySelector('[data-lire-piece]');
        var fichier = document.querySelector('[data-piece]');
        var etat = document.querySelector('[data-lecture-etat]');
        if (!bouton || !fichier || !window.fetch || !window.FormData) {
            return;
        }
        bouton.hidden = false;

        var CHAMPS = {
            date: 'entryDate',
            montant: 'amount',
            libelle: 'label',
            reference: 'documentRef',
            contrepartie: 'counterpartyName',
            communication: 'structuredReference',
            iban: 'counterpartyIban'
        };

        function dire(texte, erreur) {
            if (!etat) {
                return;
            }
            etat.hidden = !texte;
            etat.textContent = texte || '';
            etat.classList.toggle('lecture-erreur', !!erreur);
        }

        function remplir(proposition) {
            var remplis = [];

            Object.keys(CHAMPS).forEach(function (cle) {
                var valeur = proposition[cle];
                var champ = document.getElementById(CHAMPS[cle]);
                if (!valeur || !champ || champ.value.trim() !== '') {
                    return;
                }
                champ.value = valeur;
                champ.classList.add('champ-lu');
                remplis.push(champ);
            });

            // Le sens est un bouton radio, la rubrique une liste : ni l'un ni
            // l'autre ne se remplit comme un champ texte.
            if (proposition.sens) {
                var radio = document.querySelector('input[name=direction][value=' + proposition.sens + ']');
                if (radio && !radio.checked) {
                    radio.checked = true;
                    radio.dispatchEvent(new Event('change', { bubbles: true }));
                }
            }
            var rubrique = document.getElementById('category');
            if (proposition.rubrique && rubrique && rubrique.value === '') {
                rubrique.value = proposition.rubrique;
                rubrique.classList.add('champ-lu');
                remplis.push(rubrique);
            }

            if (remplis.length === 0) {
                dire('Rien de nouveau n\'a pu être lu sur cette pièce — ou les champs étaient déjà '
                    + 'remplis. Saisissez ce qui manque.', false);
                return;
            }
            dire(remplis.length + ' champ(s) proposés par la lecture, surlignés ci-dessus. '
                + 'Relisez-les avant d\'enregistrer : la lecture propose, elle ne décide pas.', false);
        }

        bouton.addEventListener('click', function () {
            if (!fichier.files || fichier.files.length === 0) {
                dire('Choisissez d\'abord un fichier.', true);
                return;
            }

            var libelle = bouton.textContent;
            bouton.disabled = true;
            bouton.textContent = 'Lecture en cours…';
            dire('', false);

            var donnees = new FormData();
            donnees.append('piece', fichier.files[0]);

            var jeton = document.querySelector('input[name=_csrf]');
            var entetes = {};
            if (jeton) {
                entetes['X-CSRF-TOKEN'] = jeton.value;
            }

            fetch('/compta/piece/lecture', {
                method: 'POST',
                body: donnees,
                headers: entetes,
                credentials: 'same-origin'
            })
                .then(function (reponse) {
                    return reponse.json().then(function (corps) {
                        return { ok: reponse.ok, corps: corps };
                    });
                })
                .then(function (resultat) {
                    if (!resultat.ok) {
                        var message = resultat.corps.erreur || resultat.corps.message
                            || 'La lecture a échoué. Saisissez la pièce à la main.';
                        dire(message, true);
                        window.afficherErreur('Lecture impossible', message);
                        return;
                    }
                    remplir(resultat.corps);
                })
                .catch(function () {
                    var message = 'La lecture n\'a pas abouti. Saisissez la pièce à la main.';
                    dire(message, true);
                    window.afficherErreur('Lecture impossible', message);
                })
                .then(function () {
                    bouton.disabled = false;
                    bouton.textContent = libelle;
                });
        });

        // Changer de fichier efface le message : il parlait du precedent.
        fichier.addEventListener('change', function () {
            dire('', false);
        });
    }

    equiperLecturePiece();

    // ------------------------------------------------------ sondages resultats
    //
    // Tableau / barres / camembert : un selecteur unique bascule toutes les
    // questions comptables. Les reponses libres restent en liste (pas de
    // data-vue sur elles). Sans ce script, la vue « barres » reste visible —
    // c'est aussi la valeur par defaut du select.

    function equiperVuesSondage() {
        document.querySelectorAll('[data-sondage-vue]').forEach(function (bloc) {
            var choix = bloc.querySelector('[data-sondage-vue-choix]');
            if (!choix) {
                return;
            }
            function appliquer() {
                var vue = choix.value;
                document.querySelectorAll('.sondage-vue[data-vue]').forEach(function (panneau) {
                    panneau.hidden = panneau.getAttribute('data-vue') !== vue;
                });
            }
            choix.addEventListener('change', appliquer);
            appliquer();
        });
    }

    equiperVuesSondage();

})();
