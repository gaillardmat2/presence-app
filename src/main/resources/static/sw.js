/* Service worker de l'application Présences.
   Stratégie volontairement simple :
     - ressources statiques : cache d'abord, réseau en secours ;
     - pages : réseau d'abord, puis cache, puis la page « hors ligne » ;
     - requêtes POST : jamais interceptées, elles doivent atteindre le serveur. */

/* Le nom du cache est une version : le changer vide entierement l'ancien au
   prochain demarrage. Il faut le faire quand une ressource cesse d'etre servie
   sous la meme URL — les gabarits demandent desormais /js/app.js et
   /css/app.css avec un parametre de version, et les anciennes entrees sans
   parametre resteraient sinon indefiniment, la strategie etant « cache
   d'abord ». C'est ainsi qu'un correctif JavaScript peut n'atteindre jamais
   ceux qui ont deja installe l'application. */
const CACHE = 'presences-v2';

const PRECACHE = [
    '/css/app.css',
    '/js/app.js',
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

    // On ne touche ni aux écritures ni aux autres origines.
    if (request.method !== 'GET' || new URL(request.url).origin !== self.location.origin) {
        return;
    }

    const isStatic = /\/(css|js|icons)\//.test(request.url) || request.url.endsWith('.webmanifest');

    if (isStatic) {
        event.respondWith(
            caches.match(request).then(function (cached) {
                return cached || fetch(request).then(function (response) {
                    const copy = response.clone();
                    caches.open(CACHE).then(function (cache) {
                        cache.put(request, copy);
                    });
                    return response;
                });
            })
        );
        return;
    }

    event.respondWith(
        fetch(request)
            .then(function (response) {
                const copy = response.clone();
                caches.open(CACHE).then(function (cache) {
                    cache.put(request, copy);
                });
                return response;
            })
            .catch(function () {
                return caches.match(request).then(function (cached) {
                    return cached || caches.match('/hors-ligne');
                });
            })
    );
});
