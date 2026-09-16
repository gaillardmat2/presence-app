package fr.clubsportif.presences.security;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * Chiffre une chaine a l'ecriture, la dechiffre a la lecture.
 *
 * <p>Pose sur un champ avec <code>@Convert</code>, il rend le chiffrement
 * invisible au reste du code : le service lit et ecrit un IBAN, la colonne
 * contient « v1:… ». Aucun appelant n'a a y penser, donc aucun ne peut
 * l'oublier.</p>
 *
 * <p>Une valeur vide devient <code>null</code> plutot qu'une chaine chiffree
 * vide : sans cela, un champ efface laisserait en base une valeur qui se
 * dechiffre en rien, indiscernable d'une donnee reelle tant qu'on ne l'ouvre
 * pas.</p>
 */
@Converter
public class ChiffreConverter implements AttributeConverter<String, String> {

    @Override
    public String convertToDatabaseColumn(String clair) {
        if (clair == null || clair.isBlank()) {
            return null;
        }
        // Sans cle — developpement local — on ecrit en clair. Le demarrage en
        // production, lui, echoue si la cle manque : voir CoffreInitialiseur.
        return Coffre.estOuvert() ? Coffre.chiffrer(clair) : clair;
    }

    @Override
    public String convertToEntityAttribute(String stocke) {
        if (stocke == null || stocke.isBlank()) {
            return null;
        }
        return Coffre.dechiffrer(stocke);
    }
}
