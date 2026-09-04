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

})();
