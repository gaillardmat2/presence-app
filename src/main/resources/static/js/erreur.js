/*
 * La fenetre d'erreur, la meme pour toute l'application.
 *
 * COMMENT ELLE S'OUVRE
 * 1. Apres une erreur cote serveur : GlobalErrorAdvice renvoie l'utilisateur
 *    sur la page d'ou il venait, et pose deux balises <meta> dans l'en-tete
 *    (voir le fragment « head » de layout.html). Ce script les lit au
 *    chargement et ouvre la fenetre. La fermer laisse donc sur la page
 *    precedente : c'est elle qui est affichee derriere.
 * 2. Sur la page d'erreur elle-meme (error.html), quand il n'y avait pas de
 *    page precedente connue : la balise « erreur-retour » vaut « arriere », et
 *    fermer la fenetre revient en arriere dans l'historique du navigateur.
 * 3. Depuis un autre script : window.afficherErreur(titre, message).
 * 4. Quand un script de la page plante : une fois par page, voir plus bas.
 *
 * Ce fichier n'a besoin de rien d'autre : il est charge sur toutes les pages,
 * y compris la connexion, ou les autres scripts ne sont pas toujours charges.
 */
(function () {
    'use strict';

    function meta(nom) {
        var balise = document.querySelector('meta[name="' + nom + '"]');
        return balise ? balise.getAttribute('content') : null;
    }

    /** Revient a la page precedente ; a defaut d'historique, a l'accueil. */
    function revenirEnArriere() {
        if (window.history.length > 1) {
            window.history.back();
        } else {
            window.location.href = '/';
        }
    }

    /**
     * Ouvre la fenetre.
     *
     * @param titre   une phrase courte : ce qui s'est passe
     * @param message l'explication, et quoi faire maintenant
     * @param options { retourArriere: true } pour revenir en arriere a la fermeture
     */
    function afficherErreur(titre, message, options) {
        var retourArriere = options && options.retourArriere;

        // Une seule fenetre a la fois : une deuxieme erreur remplace la premiere.
        var ancienne = document.getElementById('fenetre-erreur');
        if (ancienne) {
            ancienne.remove();
        }

        var fond = document.createElement('div');
        fond.id = 'fenetre-erreur';
        fond.className = 'modal-backdrop fenetre-erreur';

        var fenetre = document.createElement('div');
        fenetre.className = 'modal';
        fenetre.setAttribute('role', 'alertdialog');
        fenetre.setAttribute('aria-modal', 'true');
        fenetre.setAttribute('aria-labelledby', 'fenetre-erreur-titre');
        fenetre.setAttribute('aria-describedby', 'fenetre-erreur-message');

        var pastille = document.createElement('span');
        pastille.className = 'pill pill-danger';
        pastille.textContent = 'Oups';

        var h2 = document.createElement('h2');
        h2.className = 'modal-title';
        h2.id = 'fenetre-erreur-titre';
        h2.textContent = titre || 'Quelque chose n\'a pas marché';

        // textContent et non innerHTML : le message peut contenir ce que
        // l'utilisateur a tape, et ne doit jamais etre interprete comme du HTML.
        var p = document.createElement('p');
        p.className = 'modal-message';
        p.id = 'fenetre-erreur-message';
        p.textContent = message || 'Réessaie dans un instant.';

        var actions = document.createElement('div');
        actions.className = 'modal-actions';
        var bouton = document.createElement('button');
        bouton.type = 'button';
        bouton.className = 'btn btn-accent';
        bouton.textContent = retourArriere ? 'Revenir en arrière' : 'J\'ai compris';
        actions.appendChild(bouton);

        fenetre.appendChild(pastille);
        fenetre.appendChild(h2);
        fenetre.appendChild(p);
        fenetre.appendChild(actions);
        fond.appendChild(fenetre);
        document.body.appendChild(fond);

        function fermer() {
            document.removeEventListener('keydown', surTouche);
            fond.remove();
            if (retourArriere) {
                revenirEnArriere();
            }
        }

        function surTouche(evenement) {
            if (evenement.key === 'Escape') {
                fermer();
            }
        }

        bouton.addEventListener('click', fermer);
        document.addEventListener('keydown', surTouche);
        bouton.focus();
    }

    window.afficherErreur = afficherErreur;

    /*
     * Un script de la page qui plante. Sans ceci, un bouton cesse simplement
     * de repondre et personne ne sait pourquoi. On previent une seule fois
     * par page : une erreur en entraine souvent d'autres, et dix fenetres
     * d'affilee n'expliqueraient rien de plus. Seuls nos propres scripts
     * comptent : une extension du navigateur qui plante n'est pas notre affaire.
     */
    var dejaSignale = false;

    function erreurDeScript() {
        if (dejaSignale) {
            return;
        }
        dejaSignale = true;
        afficherErreur('Une partie de la page ne répond pas',
            'Recharge la page et réessaie. Si ça recommence, préviens un responsable.');
    }

    window.addEventListener('error', function (evenement) {
        var fichier = evenement.filename || '';
        if (fichier.indexOf(window.location.origin) === 0) {
            erreurDeScript();
        }
    });

    window.addEventListener('unhandledrejection', function () {
        erreurDeScript();
    });

    document.addEventListener('DOMContentLoaded', function () {
        var titre = meta('erreur-titre');
        var message = meta('erreur-message');
        if (titre || message) {
            afficherErreur(titre, message, { retourArriere: meta('erreur-retour') === 'arriere' });
        }
    });
})();
