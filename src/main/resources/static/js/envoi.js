/* Presences — envoi.js
   Les envois de formulaire : pas de double envoi, et quitter par le menu sans rien perdre.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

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

    // ------------------------------------- quitter par le menu sans rien perdre
    //
    // Une feuille d'appel ou un mouvement comptable en cours de saisie, et l'on
    // touche un lien du menu : la saisie est d'abord ENREGISTREE, puis on va
    // ou l'on voulait aller. Le formulaire porte un champ cache
    // [data-module-cible] ; on y met l'adresse demandee, et le serveur
    // (ModuleService.basculerSiDemande) y redirige une fois la sauvegarde faite.
    //
    // Sur la feuille d'appel, enregistrer n'est PAS valider : le formulaire part
    // vers son adresse « enregistrer » (data-action-enregistrer), la seance reste
    // ouverte. Un lien de navigation n'a pas a valider un appel a la place du
    // moniteur.
    //
    // Sans script, ou sans requestSubmit, rien n'est detourne : le garde-fou
    // « beforeunload » de la feuille d'appel previent comme avant.

    function equiperSortieSansPerte() {
        var saisie = document.querySelector('form[data-saisie-en-cours]');
        var champ = saisie ? saisie.querySelector('[data-module-cible]') : null;
        if (!saisie || !champ || typeof saisie.requestSubmit !== 'function') {
            return;
        }

        // Le formulaire porte-t-il vraiment quelque chose ? Sur la feuille
        // d'appel, le compteur de saisies en attente repond. Ailleurs, on
        // observe la frappe : un formulaire jamais touche ne retient rien.
        var touche = false;
        saisie.addEventListener('input', function () { touche = true; });
        saisie.addEventListener('change', function () { touche = true; });

        function enCours() {
            if (saisie.id === 'form-validation') {
                return window.Presences.saisieEnAttente() > 0;
            }
            return touche;
        }

        document.querySelectorAll('.menu a, .barre-bas a, .sous-menu a').forEach(function (lien) {
            var cible = lien.getAttribute('href') || '';
            // « #menu » ouvre le panneau, « # » le ferme : ce ne sont pas des sorties.
            if (cible.charAt(0) !== '/') {
                return;
            }
            lien.addEventListener('click', function (evenement) {
                if (!enCours()) {
                    return;
                }
                evenement.preventDefault();
                champ.value = cible;
                var enregistrer = saisie.getAttribute('data-action-enregistrer');
                if (enregistrer) {
                    saisie.setAttribute('action', enregistrer);
                }
                saisie.requestSubmit();
            });
        });
    }

    equiperSortieSansPerte();
})();
