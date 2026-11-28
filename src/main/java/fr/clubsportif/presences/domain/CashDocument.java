package fr.clubsportif.presences.domain;

import jakarta.persistence.*;

/**
 * Une piece justificative : la facture, le ticket, l'extrait qui prouve un
 * mouvement.
 *
 * <h2>Les octets sont ici, pas sur le mouvement</h2>
 * {@link CashEntry} est lue en liste — tout un exercice d'un coup, sur l'ecran
 * du livre. Une colonne binaire sur cette entite ferait transiter toutes les
 * factures de l'annee a chaque affichage du livre. Ici, les octets ne sont lus
 * que par la route qui les sert. C'est la meme decision que pour
 * {@link MonitorPhoto}, prise pour la meme raison.
 *
 * <h2>Sans @Lob, deliberement</h2>
 * Sur PostgreSQL, Hibernate traduit un {@code @Lob byte[]} en {@code oid} :
 * un large object stocke hors de la table, qui survit a la suppression de sa
 * ligne et demande un nettoyage explicite. Un {@code byte[]} nu se mappe en
 * {@code bytea}, ce que cree la migration. Reintroduire {@code @Lob} ferait
 * echouer la validation du schema au demarrage.
 */
@Entity
@Table(name = "cash_document")
public class CashDocument extends FichierJoint {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "entry_id", nullable = false)
    private CashEntry entry;

    // ----------------------------------------------------------- accesseurs

    public CashEntry getEntry() {
        return entry;
    }

    public void setEntry(CashEntry entry) {
        this.entry = entry;
    }

}
