package fr.clubsportif.presences.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;

/**
 * Une sous-categorie ajoutee au plan comptable apres coup, par un
 * administrateur systeme.
 *
 * <h2>Pourquoi une table, a cote de {@link PlanComptable}</h2>
 * {@link PlanComptable} est volontairement fige dans le code : ce sont les
 * mots exacts des comptes 2022 du club, une donnee historique qui ne se
 * modifie pas depuis un ecran. Mais le vocabulaire d'un club vit : une
 * nouvelle activite, une nouvelle ligne de depense recurrente, et il faut un
 * endroit ou l'ajouter sans toucher au code ni redeployer. C'est le role de
 * cette table — {@link fr.clubsportif.presences.service.PlanComptableService}
 * assemble les deux a l'affichage, l'historique d'abord, puis les ajouts.
 *
 * <h2>Pourquoi reserve au sysadmin</h2>
 * Ce vocabulaire est partage par tous les clubs et figure ensuite dans l'etat
 * annuel : l'ouvrir a chaque gerant de club ferait diverger la nomenclature
 * d'un club a l'autre, exactement ce que {@link CashCategory} refuse deja pour
 * les rubriques legales. La sous-categorie reste plus souple qu'elles — elle
 * ne conditionne aucun depot — mais sa creation reste un geste rare et
 * partage, pas un reglage de club.
 */
@Entity
@Table(name = "plan_comptable_line")
public class PlanComptableLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private CashCategory category;

    @NotBlank(message = "Le libelle est obligatoire")
    @Column(nullable = false, length = 160)
    private String label;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    // ----------------------------------------------------------- accesseurs

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public CashCategory getCategory() {
        return category;
    }

    public void setCategory(CashCategory category) {
        this.category = category;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
