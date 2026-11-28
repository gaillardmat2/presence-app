/* Presences — partage.js
   Les pages partagees : prevenir quand quelqu'un d'autre a modifie la feuille.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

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
                    if (texte && window.Presences.saisieEnAttente() > 0) {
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
})();
