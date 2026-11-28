/* Presences — compta.js
   La comptabilite : lecture automatique d'une piece justificative.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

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
})();
