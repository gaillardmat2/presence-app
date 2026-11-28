/* Service worker de l'application Présences.
   Stratégie volontairement simple :
     - ressources statiques : cache d'abord, réseau en secours ;
     - pages : réseau d'abord, puis cache, puis la page « hors ligne » ;
     - requêtes POST : jamais interceptées, elles doivent atteindre le serveur. */

/* Le nom du cache est une version : le changer vide entierement l'ancien au
   prochain demarrage. Il faut le faire quand une ressource cesse d'etre servie
   sous la meme URL — les gabarits demandent les scripts de /js/ et
   /css/app.css avec un parametre de version, et les anciennes entrees sans
   parametre resteraient sinon indefiniment, la strategie etant « cache
   d'abord ». C'est ainsi qu'un correctif JavaScript peut n'atteindre jamais
   ceux qui ont deja installe l'application. */
const CACHE = 'presences-v5';

/* Ce qui se telecharge plutot que de s'afficher. Cliquer un lien vers un
   classeur declenche une NAVIGATION du point de vue du navigateur : le service
   worker la voyait donc passer comme une page, la servait via respondWith(),
   en clonait le corps pour le mettre en cache, et — au moindre echec reseau —
   rendait a la place la page « hors ligne ». Autrement dit, un export pouvait
   ne rien telecharger du tout, sans le moindre message.

   Un fichier binaire n'a rien a faire dans ce cache : il n'est jamais relu
   hors ligne, il pese lourd, et il est produit a la demande — celui d'hier ne
   vaut plus rien aujourd'hui. */
const TELECHARGEMENTS = /\.(xlsx|csv|coda|pdf|zip)$/i;

const PRECACHE = [
    '/css/app.css',
    '/js/commun.js',
    '/js/recherche.js',
    '/js/appel.js',
    '/js/formulaires.js',
    '/js/navigation.js',
    '/js/confirmations.js',
    '/js/partage.js',
    '/js/envoi.js',
    '/js/compta.js',
    '/js/sondages.js',
    '/js/erreur.js',
    '/manifest.webmanifest',
    '/hors-ligne',
    '/icons/icon.svg'
];

self.addEventListener('install', function (event) {
    event.waitUntil(
        caches.open(CACHE)
            .then(function (cache) {
                return cache.addAll(PRECACHE);
            })
            .then(function () {
                return self.skipWaiting();
            })
    );
});

self.addEventListener('activate', function (event) {
    event.waitUntil(
        caches.keys()
            .then(function (keys) {
                return Promise.all(keys
                    .filter(function (key) {
                        return key !== CACHE;
                    })
                    .map(function (key) {
                        return caches.delete(key);
                    }));
            })
            .then(function () {
                return self.clients.claim();
            })
    );
});

self.addEventListener('fetch', function (event) {
    const request = event.request;
    const url = new URL(request.url);

    // On ne touche ni aux écritures ni aux autres origines.
    if (request.method !== 'GET' || url.origin !== self.location.origin) {
        return;
    }

    const isStatic = /\/(css|js|icons)\//.test(url.pathname) || url.pathname.endsWith('.webmanifest');

    if (isStatic) {
        event.respondWith(
            caches.match(request).then(function (cached) {
                return cached || fetch(request).then(function (response) {
                    const copy = response.clone();
                    caches.open(CACHE)
                        .then(function (cache) { return cache.put(request, copy); })
                        .catch(function () { /* le cache est un confort, pas une condition */ });
                    return response;
                });
            })
        );
        return;
    }

    /* Tout ce qui n'est pas une page se passe de nous : un classeur exporté,
       une photo, une pièce justificative. Ne pas appeler respondWith() les
       laisse suivre le chemin normal du navigateur — c'est le plus sûr pour un
       téléchargement, et cela évite de garder en cache des octets que personne
       ne relira. */
    if (request.mode !== 'navigate' || TELECHARGEMENTS.test(url.pathname)) {
        return;
    }

    /* Restent les vraies pages : réseau d'abord, cache en secours, page « hors
       ligne » en dernier recours. Seul le HTML abouti entre au cache : une
       erreur 500 ou une redirection mise en cache se rejouerait ensuite hors
       ligne comme si elle était la page. */
    event.respondWith(
        fetch(request)
            .then(function (response) {
                const type = response.headers.get('content-type') || '';
                if (response.ok && type.indexOf('text/html') !== -1) {
                    const copy = response.clone();
                    caches.open(CACHE)
                        .then(function (cache) { return cache.put(request, copy); })
                        .catch(function () { /* idem : jamais bloquant */ });
                }
                return response;
            })
            .catch(function () {
                return caches.match(request).then(function (cached) {
                    return cached || caches.match('/hors-ligne');
                });
            })
    );
});
