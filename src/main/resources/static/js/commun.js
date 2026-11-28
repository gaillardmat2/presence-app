/* Presences — commun.js
   Ce qui sert a toutes les pages : le service worker (application hors ligne),
   les messages de confirmation qui s'effacent, le bandeau « pas de reseau ».
   Il cree aussi window.Presences, le petit espace partage entre les fichiers.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

    // L'espace partage entre les fichiers. Un seul nom global, pour ne pas en
    // semer partout. saisieEnAttente : combien de statuts de la feuille d'appel
    // attendent la validation (appel.js le renseigne ; partage.js et envoi.js
    // le lisent avant de quitter ou recharger la page).
    window.Presences = window.Presences || {
        saisieEnAttente: function () {
            return 0;
        }
    };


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
})();
