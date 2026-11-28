/* Presences — sondages.js
   Les sondages : le choix de la vue des resultats.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

    // ------------------------------------------------------ sondages resultats
    //
    // Tableau / barres / camembert : un selecteur unique bascule toutes les
    // questions comptables. Les reponses libres restent en liste (pas de
    // data-vue sur elles). Sans ce script, la vue « barres » reste visible —
    // c'est aussi la valeur par defaut du select.

    function equiperVuesSondage() {
        document.querySelectorAll('[data-sondage-vue]').forEach(function (bloc) {
            var choix = bloc.querySelector('[data-sondage-vue-choix]');
            if (!choix) {
                return;
            }
            function appliquer() {
                var vue = choix.value;
                document.querySelectorAll('.sondage-vue[data-vue]').forEach(function (panneau) {
                    panneau.hidden = panneau.getAttribute('data-vue') !== vue;
                });
            }
            choix.addEventListener('change', appliquer);
            appliquer();
        });
    }

    equiperVuesSondage();
})();
