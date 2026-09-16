package fr.clubsportif.presences.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Un montant en centimes, chiffre en base.
 *
 * <h2>Le type Java ne change pas, la colonne si</h2>
 * Le code continue de manipuler un <code>Integer</code> de centimes ; c'est la
 * colonne qui devient du texte, puisqu'un chiffre chiffre n'est plus un nombre.
 * Consequence a connaitre : on ne peut plus trier ni filtrer sur ce montant en
 * SQL. C'est acceptable ici — aucune requete de l'application ne le faisait,
 * les totaux sont calcules en Java — et ce serait redhibitoire ailleurs.
 *
 * <h2>Les valeurs anterieures se lisent encore</h2>
 * Une colonne peut contenir, pendant la reprise, aussi bien « v1:… » qu'un
 * « 1400 » ecrit avant le chiffrement. {@link Coffre#dechiffrer} rend tel quel
 * ce qui ne porte pas la marque, et la conversion en nombre suit : l'application
 * fonctionne donc pendant toute la transition, au lieu de tomber sur chaque
 * ligne pas encore reprise.
 */
@Converter
public class MontantChiffreConverter implements AttributeConverter<Integer, String> {

    @Override
    public String convertToDatabaseColumn(Integer centimes) {
        if (centimes == null) {
            return null;
        }
        String texte = String.valueOf(centimes);
        return Coffre.estOuvert() ? Coffre.chiffrer(texte) : texte;
    }

    @Override
    public Integer convertToEntityAttribute(String stocke) {
        if (stocke == null || stocke.isBlank()) {
            return null;
        }
        String clair = Coffre.dechiffrer(stocke);
        try {
            return Integer.valueOf(clair.trim());
        } catch (NumberFormatException e) {
            // Une valeur illisible ne doit pas empecher d'ouvrir une fiche : on
            // rend « pas de montant », ce qui se voit a l'ecran et se corrige,
            // plutot que de faire tomber l'ecran entier sur une seule ligne.
            return null;
        }
    }
}
