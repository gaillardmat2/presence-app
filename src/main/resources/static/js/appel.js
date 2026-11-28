/* Presences — appel.js
   La feuille d'appel : les statuts retenus dans la page, puis envoyes ensemble.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

    // ------------------------------------------------------------- l'appel
    //
    // Sans ce script, chaque bouton de statut est un envoi : la feuille reste
    // utilisable, simplement plus bavarde. Avec lui, les statuts sont retenus
    // dans la page et partent tous à la validation, en une seule requête.
    //
    // Conséquence assumée, et c'est pourquoi la page le dit : tant qu'on n'a
    // pas validé, rien n'est en base. D'où le garde-fou au départ de la page.

    // Combien de statuts touchés attendent la validation : equiperAppel le
    // publie dans window.Presences.saisieEnAttente (voir commun.js).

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

        window.Presences.saisieEnAttente = nombreDeChoix;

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
})();
