/* Presences — confirmations.js
   Les confirmations avant une action sensible (suppression, reinitialisation...).

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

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
})();
