/* Presences — navigation.js
   Revenir au bon endroit : recharger au retour en arriere, et revenir la ou l'on etait parti.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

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
})();
