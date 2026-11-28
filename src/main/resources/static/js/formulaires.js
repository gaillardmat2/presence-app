/* Presences — formulaires.js
   Les aides des formulaires : mots de passe, grade, jours, horaires, plan comptable, apercu photo.

   Charge sur toutes les pages, dans l'ordre, par le fragment « scripts » de
   layout.html. Chaque fonction ne fait rien si les elements qu'elle cherche ne
   sont pas dans la page. */

(function () {
    'use strict';

    // ------------------------------------------------------ mots de passe
    //
    // Un bouton pour montrer ce que l'on tape. Ajouté ici plutôt que dans
    // chaque gabarit : tout champ de mot de passe, présent ou à venir, en
    // hérite sans qu'on ait à y penser.

    function equiperMotsDePasse() {
        document.querySelectorAll('input[type=password]').forEach(function (champ) {
            if (champ.dataset.revelable) {
                return;
            }
            champ.dataset.revelable = 'oui';

            var enveloppe = document.createElement('div');
            enveloppe.className = 'password-wrap';
            champ.parentNode.insertBefore(enveloppe, champ);
            enveloppe.appendChild(champ);

            var bouton = document.createElement('button');
            bouton.type = 'button';
            bouton.className = 'password-toggle';
            bouton.textContent = 'Afficher';
            bouton.setAttribute('aria-pressed', 'false');
            bouton.setAttribute('aria-label', 'Afficher le mot de passe');

            bouton.addEventListener('click', function () {
                var etaitVisible = champ.type === 'text';
                champ.type = etaitVisible ? 'password' : 'text';
                bouton.textContent = etaitVisible ? 'Afficher' : 'Masquer';
                bouton.setAttribute('aria-pressed', etaitVisible ? 'false' : 'true');
                bouton.setAttribute('aria-label',
                    etaitVisible ? 'Afficher le mot de passe' : 'Masquer le mot de passe');
                champ.focus();
            });

            enveloppe.appendChild(bouton);
        });
    }

    equiperMotsDePasse();


    // --------------------------------------------------- grade d'un eleve
    //
    // La liste des ceintures contient les deux cursus, en deux groupes. Choisir
    // un cursus ne garde que le sien : c'est un confort de lecture, plus une
    // règle — le serveur déduit désormais le cursus de la ceinture reçue.
    //
    // AUCUN cursus choisi montre donc TOUT, et non plus rien. La règle
    // précédente disait « visible seulement si le cursus est choisi ET
    // correspond » : sur une fiche sans grade — le cas de tous les moniteurs
    // dont on n'a jamais saisi la ceinture — elle masquait les deux groupes, et
    // la liste « Ceinture » n'offrait plus que « Aucune ». L'écran semblait en
    // panne alors qu'il attendait un choix dans une liste d'à côté.
    //
    // Changer de cursus vide la sélection, et c'est voulu : les deux
    // progressions n'ont pas d'équivalence, et convertir à la place du
    // professeur se tromperait sans que personne ne le voie. L'ancienne
    // ceinture est rappelée sous le champ, pour mémoire.

    function equiperGrade() {
        var categorie = document.querySelector('select[data-grade=categorie]');
        var ceinture = document.querySelector('select[data-grade=ceinture]');
        if (!categorie || !ceinture) {
            return;
        }
        var rappel = document.querySelector('[data-grade=rappel]');
        var groupes = ceinture.querySelectorAll('optgroup[data-grade-groupe]');
        var depart = ceinture.value;
        var libelleDepart = ceinture.options[ceinture.selectedIndex]
            ? ceinture.options[ceinture.selectedIndex].textContent : '';

        function filtrer(premierAffichage) {
            var choisi = categorie.value;
            groupes.forEach(function (groupe) {
                var visible = choisi === '' || groupe.getAttribute('data-grade-groupe') === choisi;
                groupe.hidden = !visible;
                groupe.disabled = !visible;
            });

            var actuel = ceinture.options[ceinture.selectedIndex];
            var parent = actuel ? actuel.parentElement : null;
            var horsCursus = parent && parent.tagName === 'OPTGROUP' && parent.disabled;

            if (horsCursus) {
                ceinture.value = '';
            }
            if (rappel) {
                if (!premierAffichage && depart && ceinture.value === '' && libelleDepart) {
                    rappel.textContent = 'Ancienne ceinture : ' + libelleDepart
                        + '. Choisissez le grade atteint dans le nouveau cursus.';
                } else if (categorie.value === '') {
                    rappel.textContent = 'Les deux cursus sont proposés. '
                        + 'Le cursus se déduit de la ceinture choisie.';
                } else {
                    rappel.textContent = '';
                }
            }
        }

        categorie.addEventListener('change', function () { filtrer(false); });
        filtrer(true);
    }

    equiperGrade();

    // ------------------------------------------- plafond de cases a cocher
    //
    // Un groupe s'entraine au plus deux jours. Le serveur le verifie et le dit,
    // mais decouvrir la borne APRES avoir rempli la fiche et clique, c'est la
    // decouvrir trop tard. Les cases restantes se desactivent donc des que le
    // plafond est atteint, et une phrase apparait pour expliquer pourquoi elles
    // ne repondent plus — une case grisee sans raison est pire qu'un refus.
    //
    // Rien n'est retire de l'envoi : desactiver une case NON COCHEE ne change
    // pas ce qui part. Les cases cochees, elles, restent actives, sans quoi on
    // ne pourrait plus revenir sur son choix.

    function equiperPlafondJours() {
        document.querySelectorAll('[data-max-jours]').forEach(function (bloc) {
            var plafond = parseInt(bloc.getAttribute('data-max-jours'), 10);
            if (!plafond || plafond < 1) {
                return;
            }
            var cases = bloc.querySelectorAll('input[type=checkbox]');
            if (!cases.length) {
                return;
            }
            var message = bloc.querySelector('[data-max-jours-message]');

            var ajuster = function () {
                var coches = 0;
                cases.forEach(function (c) { if (c.checked) { coches += 1; } });
                var atteint = coches >= plafond;
                cases.forEach(function (c) { c.disabled = atteint && !c.checked; });
                if (message) { message.hidden = !atteint; }
            };

            cases.forEach(function (c) { c.addEventListener('change', ajuster); });
            ajuster();
        });
    }

    equiperPlafondJours();

    // ------------------------- les horaires propres a un jour
    //
    // La fiche groupe rend une ligne d'horaire par jour de la semaine, et le
    // serveur ne retient que celles des jours coches. Sans JavaScript, les sept
    // lignes restent visibles : c'est un peu long mais parfaitement utilisable,
    // et rien ne s'ecrit de travers. Avec, on ne montre que les jours du groupe.
    //
    // Le marqueur est un attribut FIXE et les valeurs vivent ailleurs : un
    // attribut qui sert de marqueur et porte en meme temps une valeur posee par
    // Thymeleaf disparait des que cette valeur est nulle, et la fonction cesse
    // de s'activer en silence. La lecon a deja coute une fonctionnalite entiere.
    function equiperHorairesParJour() {
        document.querySelectorAll('[data-horaires-jours]').forEach(function (bloc) {
            var lignes = bloc.querySelectorAll('[data-jour-horaire]');
            if (!lignes.length) {
                return;
            }
            // Les cases a cocher vivent dans le bloc voisin, pas dans celui-ci.
            var cases = document.querySelectorAll('.jours-choix input[type=checkbox][name=days]');
            if (!cases.length) {
                return;
            }

            var ajuster = function () {
                var choisis = {};
                cases.forEach(function (c) { if (c.checked) { choisis[c.value] = true; } });
                lignes.forEach(function (ligne) {
                    var visible = !!choisis[ligne.getAttribute('data-jour-nom')];
                    ligne.classList.toggle('jour-horaire-masque', !visible);
                });
            };

            cases.forEach(function (c) { c.addEventListener('change', ajuster); });
            ajuster();
        });
    }

    equiperHorairesParJour();

    // ------------------------------- la ligne du plan comptable
    //
    // Les huit rubriques du modele belge sont imposees, et trop larges pour
    // decrire une depense : « Services et biens divers » ne dit pas si c'est la
    // salle, la banque ou le site internet. Le detail vivait donc dans le
    // libelle, un champ libre — ou l'on ecrit « t-shirts », puis « T-Shirt »,
    // puis « tshirts club », et ou trois lignes finissent par dire la meme
    // chose sans se regrouper nulle part.
    //
    // La liste « Ligne du plan comptable » propose les lignes que le club
    // emploie deja. Chacune sait sa rubrique : la choisir positionne la
    // rubrique legale ET remplit le libelle. Ce n'est qu'un raccourci — les
    // deux champs restent modifiables juste en dessous.
    //
    // Sans script, la liste ne fait rien et les deux champs se remplissent a la
    // main, comme avant. Rien ne depend d'elle.

    function equiperLigneDuPlan() {
        var plan = document.querySelector('[data-plan-ligne]');
        var champ = document.querySelector('[data-libelles]');
        var rubrique = document.getElementById('category');
        if (!plan || !champ || !rubrique) {
            return;
        }

        // L'autocompletion a la frappe, en plus : elle suit la rubrique.
        var suivreListe = function () {
            var liste = document.getElementById('libelles-' + rubrique.value);
            if (liste) {
                champ.setAttribute('list', liste.id);
            } else {
                champ.removeAttribute('list');
            }
        };

        plan.addEventListener('change', function () {
            var choisi = plan.options[plan.selectedIndex];
            var categorie = choisi ? choisi.getAttribute('data-categorie') : null;
            if (!categorie) {
                return;
            }

            // LE SENS D'ABORD, et c'est ce qui manquait.
            //
            // Le serveur refuse une rubrique qui ne correspond pas au sens du
            // mouvement — « La rubrique ne correspond pas au sens ». Choisir une
            // ligne de depense sur un mouvement reste « Recette » posait donc
            // une rubrique de depense a cote d'un sens de recette, et
            // l'enregistrement echouait. Rien n'arrivait en base, et l'ecran ne
            // disait pas pourquoi.
            //
            // Une ligne du plan sait de quel cote elle est : on pose le sens
            // avec elle, et le couple reste coherent.
            var sens = choisi.getAttribute('data-sens');
            if (sens) {
                var boutons = document.querySelectorAll('input[type="radio"][name="direction"]');
                Array.prototype.forEach.call(boutons, function (bouton) {
                    if (bouton.value === sens && !bouton.checked) {
                        bouton.checked = true;
                        bouton.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                });
            }

            rubrique.value = categorie;

            // Le libelle n'est rempli que s'il est vide.
            //
            // Il l'ecrasait, et c'etait une perte : sur une ligne venue de la
            // banque, le libelle porte le recit de l'operation — « Virement
            // SEPA Vers: FFFKAMA ... » — et la ligne du plan est desormais
            // rangee a part, dans son propre champ. Ecraser l'un avec l'autre
            // revenait a remplacer ce qui s'est passe par la case ou on l'a
            // range. Sur une saisie a la main, le champ est vide et le
            // raccourci rend toujours service.
            if (!champ.value.trim()) {
                champ.value = plan.value;
            }

            // Les autres scripts et la validation du navigateur ecoutent
            // « change » et « input » : une valeur posee par programme ne les
            // emet pas d'elle-meme.
            rubrique.dispatchEvent(new Event('change', { bubbles: true }));
            champ.dispatchEvent(new Event('input', { bubbles: true }));
        });

        // Le meme libelle existe des deux cotes du plan : « T-SHIRT » est une
        // recette (vente) et une depense (achat), « Souper club » aussi. Deux
        // options portent donc la meme valeur, et le navigateur retient la
        // derniere que Thymeleaf a marquee selectionnee — pas forcement celle
        // de la rubrique du mouvement. On choisit ici sur le COUPLE
        // (libelle, rubrique), qui lui est unique.
        var voulu = plan.getAttribute('data-plan-choisi');
        if (voulu) {
            for (var i = 0; i < plan.options.length; i++) {
                var option = plan.options[i];
                if (option.value === voulu
                        && option.getAttribute('data-categorie') === rubrique.value) {
                    plan.selectedIndex = i;
                    break;
                }
            }
        }

        rubrique.addEventListener('change', suivreListe);
        suivreListe();
    }

    equiperLigneDuPlan();

    // ------------------------------------------- apercu d'une photo choisie
    //
    // Choisir un fichier ne montrait rien : le cadre gardait les initiales
    // jusqu'a l'enregistrement, et on ne savait pas si le bon fichier avait ete
    // pris — ni, sur telephone, si la photo etait a l'endroit. L'apercu se
    // fabrique ici, sans aucun aller-retour serveur : le fichier est deja dans
    // le navigateur.
    //
    // Rien n'est envoye tant qu'on n'enregistre pas. Sans script, le formulaire
    // marche exactement comme avant.

    function equiperApercuPhoto() {
        var champs = document.querySelectorAll('input[type="file"][data-apercu]');
        Array.prototype.forEach.call(champs, function (champ) {
            var cadre = document.querySelector(champ.getAttribute('data-apercu'));
            if (!cadre || typeof FileReader === 'undefined') {
                return;
            }

            champ.addEventListener('change', function () {
                var fichier = champ.files && champ.files[0];
                if (!fichier || fichier.type.indexOf('image/') !== 0) {
                    return;
                }
                var lecteur = new FileReader();
                lecteur.onload = function () {
                    // Le cadre contient soit une image deja la, soit les
                    // initiales. On remplace son contenu par l'image choisie et
                    // on annonce que c'est un apercu : une photo qui apparait
                    // sans un mot laisse croire qu'elle est deja enregistree.
                    var image = cadre.querySelector('img');
                    if (!image) {
                        cadre.innerHTML = '';
                        image = document.createElement('img');
                        cadre.appendChild(image);
                    }
                    image.src = lecteur.result;
                    image.alt = 'Aperçu de la photo choisie';
                    cadre.classList.add('photo-apercu');

                    var note = cadre.parentNode.querySelector('[data-apercu-note]');
                    if (note) {
                        note.hidden = false;
                    }
                };
                lecteur.readAsDataURL(fichier);
            });
        });
    }

    equiperApercuPhoto();
})();
