package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.CashEntry;
import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Montants;
import fr.clubsportif.presences.domain.OpeningBalance;
import fr.clubsportif.presences.repository.OpeningBalanceRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Le solde d'ouverture, et ce qu'il permet enfin d'afficher : un solde reel.
 *
 * <h2>Le livre ne connait que des mouvements</h2>
 * « 456,78 EUR en banque » sur un tableau de bord ne voulait rien dire tant que
 * c'etait la <em>variation</em> de l'exercice. Un club qui commence a tenir ses
 * comptes ici en janvier a des milliers d'euros que le livre ignore. L'ouverture
 * se saisit donc une fois par exercice, et tout le reste en decoule :
 * cloture = ouverture + mouvements.
 *
 * <h2>Le chainage est un controle, pas une commodite</h2>
 * L'ouverture d'un exercice doit egaler la cloture du precedent. Quand les deux
 * existent et different, quelque chose a ete oublie ou saisi deux fois — et
 * c'est exactement le genre d'erreur qui ne se voit qu'un an plus tard, au
 * moment ou plus personne ne se rappelle pourquoi. L'ecart est donc calcule et
 * montre, pas seulement rendu possible.
 */
@Service
public class OpeningBalanceService {

    private final OpeningBalanceRepository repository;
    private final CashBookService livre;
    private final ClubService clubService;
    private final AccessGuard guard;

    public OpeningBalanceService(OpeningBalanceRepository repository,
                                 CashBookService livre,
                                 ClubService clubService,
                                 AccessGuard guard) {
        this.repository = repository;
        this.livre = livre;
        this.clubService = clubService;
        this.guard = guard;
    }

    // ------------------------------------------------------------- arithmetique

    /**
     * Ouverture, mouvements et cloture, pour un exercice.
     *
     * <p>Sans dependance : c'est de l'addition, et cela se teste comme telle.</p>
     */
    public record Soldes(int annee,
                         boolean ouvertureSaisie,
                         long ouvertureBanque, long ouvertureCaisse,
                         long mouvementsBanque, long mouvementsCaisse) {

        public long clotureBanque() {
            return ouvertureBanque + mouvementsBanque;
        }

        public long clotureCaisse() {
            return ouvertureCaisse + mouvementsCaisse;
        }

        public long ouvertureTotal() {
            return ouvertureBanque + ouvertureCaisse;
        }

        public long mouvementsTotal() {
            return mouvementsBanque + mouvementsCaisse;
        }

        public long clotureTotal() {
            return clotureBanque() + clotureCaisse();
        }

        /** Un solde negatif se signale : il change la couleur, pas seulement le signe. */
        public boolean isDecouvert() {
            return clotureTotal() < 0;
        }

        // Les gabarits lisent des getX()/isX(), pas l'accesseur canonique d'un
        // record. C'est la convention du reste du projet.

        public int getAnnee() {
            return annee;
        }

        public boolean isOuvertureSaisie() {
            return ouvertureSaisie;
        }

        public String getOuvertureBanque() {
            return Montants.format(ouvertureBanque);
        }

        public String getOuvertureCaisse() {
            return Montants.format(ouvertureCaisse);
        }

        public String getOuvertureTotal() {
            return Montants.format(ouvertureTotal());
        }

        public String getMouvementsBanque() {
            return Montants.format(mouvementsBanque);
        }

        public String getMouvementsCaisse() {
            return Montants.format(mouvementsCaisse);
        }

        public String getMouvementsTotal() {
            return Montants.format(mouvementsTotal());
        }

        public String getClotureBanque() {
            return Montants.format(clotureBanque());
        }

        public String getClotureCaisse() {
            return Montants.format(clotureCaisse());
        }

        public String getClotureTotal() {
            return Montants.format(clotureTotal());
        }

        public long getClotureTotalCents() {
            return clotureTotal();
        }
    }

    // ---------------------------------------------------------------- lecture

    @Transactional(readOnly = true)
    public OpeningBalance pour(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        return repository.findByClubIdAndYear(clubId, annee).orElse(null);
    }

    /** Les soldes d'un exercice, ouverture comprise si elle a ete saisie. */
    @Transactional(readOnly = true)
    public Soldes soldes(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        OpeningBalance ouverture = repository.findByClubIdAndYear(clubId, annee).orElse(null);
        CashBookService.Totaux mouvements = livre.totaux(livre.livre(clubId, annee));
        return new Soldes(annee,
                ouverture != null,
                ouverture == null ? 0 : ouverture.getBankCents(),
                ouverture == null ? 0 : ouverture.getCashCents(),
                mouvements.banque(), mouvements.caisse());
    }

    /**
     * L'ecart entre l'ouverture saisie et la cloture de l'exercice precedent,
     * ou null si l'une des deux manque.
     *
     * <p>Zero veut dire « les deux exercices se tiennent ». Une valeur non nulle
     * veut dire qu'un mouvement manque quelque part, et il vaut mieux
     * l'apprendre maintenant qu'au depot des comptes.</p>
     */
    @Transactional(readOnly = true)
    public Long ecartAvecLExercicePrecedent(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        OpeningBalance ouverture = repository.findByClubIdAndYear(clubId, annee).orElse(null);
        if (ouverture == null) {
            return null;
        }
        // Sans ouverture ni mouvement l'annee d'avant, il n'y a rien a comparer :
        // c'est le premier exercice tenu dans l'application, et son ouverture
        // vient d'ailleurs.
        List<CashEntry> precedents = livre.livre(clubId, annee - 1);
        boolean ouverturePrecedente = repository.findByClubIdAndYear(clubId, annee - 1).isPresent();
        if (precedents.isEmpty() && !ouverturePrecedente) {
            return null;
        }
        Soldes avant = soldes(clubId, annee - 1);
        return ouverture.getTotalCents() - avant.clotureTotal();
    }

    // --------------------------------------------------------------- ecriture

    @Transactional
    public OpeningBalance enregistrer(Long clubId, int annee, long banqueCentimes,
                                      long caisseCentimes, String note, Monitor auteur) {
        guard.requireClubAccess(clubId);
        Club club = clubService.requireClub(clubId);

        OpeningBalance ouverture = repository.findByClubIdAndYear(clubId, annee)
                .orElseGet(OpeningBalance::new);
        ouverture.setClub(club);
        ouverture.setYear(annee);
        ouverture.setBankCents(banqueCentimes);
        ouverture.setCashCents(caisseCentimes);
        ouverture.setNote(note == null || note.isBlank() ? null : note.trim());
        if (ouverture.getCreatedBy() == null) {
            ouverture.setCreatedBy(auteur);
        }
        return repository.save(ouverture);
    }

    /**
     * Reprend la cloture de l'exercice precedent comme ouverture de celui-ci.
     *
     * <p>C'est le geste normal d'un changement d'annee, et il n'y a aucune
     * raison de le faire a la main : le chiffre existe deja, et le retaper
     * n'ajoute qu'une occasion de se tromper.</p>
     */
    @Transactional
    public OpeningBalance reprendreLaCloture(Long clubId, int annee, Monitor auteur) {
        guard.requireClubAccess(clubId);
        Soldes avant = soldes(clubId, annee - 1);
        if (!avant.ouvertureSaisie() && livre.livre(clubId, annee - 1).isEmpty()) {
            throw new IllegalArgumentException(
                    "L'exercice " + (annee - 1) + " n'a ni solde d'ouverture ni mouvement : "
                            + "il n'y a pas de clôture à reprendre.");
        }
        return enregistrer(clubId, annee, avant.clotureBanque(), avant.clotureCaisse(),
                "Clôture de l'exercice " + (annee - 1) + ", reprise automatiquement", auteur);
    }

    @Transactional
    public void supprimer(Long clubId, int annee) {
        guard.requireClubAccess(clubId);
        repository.findByClubIdAndYear(clubId, annee).ifPresent(repository::delete);
    }

}
