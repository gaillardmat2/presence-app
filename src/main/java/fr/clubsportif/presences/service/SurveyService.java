package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.QuestionType;
import fr.clubsportif.presences.domain.Survey;
import fr.clubsportif.presences.domain.SurveyAnswer;
import fr.clubsportif.presences.domain.SurveyAudience;
import fr.clubsportif.presences.domain.SurveyParticipation;
import fr.clubsportif.presences.domain.SurveyQuestion;
import fr.clubsportif.presences.domain.SurveyResponse;
import fr.clubsportif.presences.domain.SurveyStatus;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.repository.SurveyAnswerRepository;
import fr.clubsportif.presences.repository.SurveyParticipationRepository;
import fr.clubsportif.presences.repository.SurveyQuestionRepository;
import fr.clubsportif.presences.repository.SurveyRepository;
import fr.clubsportif.presences.repository.SurveyResponseRepository;
import fr.clubsportif.presences.security.CurrentUser;
import fr.clubsportif.presences.security.MonitorPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Les sondages : ecrire un formulaire, le publier, lire ce qui revient.
 *
 * <h2>Un brouillon se modifie, un sondage ouvert non</h2>
 * Tant que personne n'a repondu, tout bouge. Des la premiere reponse, les
 * questions sont figees : changer l'intitule d'une question apres coup rendrait
 * incomparables les reponses deja donnees, et personne ne s'en apercevrait a la
 * lecture des resultats.
 *
 * <h2>L'anonymat n'est pas un affichage</h2>
 * Un sondage anonyme n'ecrit aucun auteur sur ses reponses. Il n'y a donc rien a
 * demasquer, ni par un ecran oublie, ni par un export, ni par une requete en
 * base. C'est la seule facon de tenir la promesse faite en tete du formulaire —
 * et c'est aussi ce qui rend les reponses utilisables.
 *
 * <h2>Ce que le formulaire renvoie n'est pas de confiance</h2>
 * Une valeur cochee est verifiee contre les propositions de la question, un
 * nombre doit etre un nombre, une date une date. Sans cela, une requete
 * fabriquee a la main ecrirait n'importe quoi dans les resultats — et un
 * resultat faux se lit comme un resultat.
 */
@Service
public class SurveyService {

    private static final SecureRandom ALEA = new SecureRandom();

    private static final Logger log = LoggerFactory.getLogger(SurveyService.class);

    private final SurveyRepository surveys;
    private final SurveyQuestionRepository questions;
    private final SurveyResponseRepository responses;
    private final SurveyAnswerRepository answers;
    private final SurveyParticipationRepository participations;
    private final MonitorRepository monitors;
    private final CurrentUser currentUser;
    private final MailService mailService;
    private final fr.clubsportif.presences.config.AppProperties properties;

    public SurveyService(SurveyRepository surveys,
                         SurveyQuestionRepository questions,
                         SurveyResponseRepository responses,
                         SurveyAnswerRepository answers,
                         SurveyParticipationRepository participations,
                         MonitorRepository monitors,
                         CurrentUser currentUser,
                         MailService mailService,
                         fr.clubsportif.presences.config.AppProperties properties) {
        this.surveys = surveys;
        this.questions = questions;
        this.responses = responses;
        this.answers = answers;
        this.participations = participations;
        this.monitors = monitors;
        this.currentUser = currentUser;
        this.mailService = mailService;
        this.properties = properties;
    }

    // ---------------------------------------------------------------- lecture

    /**
     * Les sondages qu'une personne peut voir dans un club : les siens.
     *
     * <p>Un sondage appartient a qui l'a ecrit. Ce n'est pas une question de
     * role : un moniteur qui interroge son groupe sur les dates d'un stage n'a
     * aucune raison de voir les brouillons du gerant, ni l'inverse. Un
     * administrateur systeme, lui, voit tout — c'est ce qui permet de repondre
     * a « mon sondage a disparu ».</p>
     */
    @Transactional(readOnly = true)
    public List<Survey> duClub(Long clubId) {
        exigerAppartenance(clubId);
        List<Survey> tous = surveys.findByClubIdOrderByCreatedAtDesc(clubId);
        if (estSysadmin()) {
            return tous;
        }
        Long moi = monId();
        List<Survey> miens = new ArrayList<>();
        for (Survey sondage : tous) {
            if (sondage.getCreatedBy() != null && sondage.getCreatedBy().getId().equals(moi)) {
                miens.add(sondage);
            }
        }
        return miens;
    }

    /**
     * Un sondage, pour les ecrans de gestion : le sien, ou n'importe lequel
     * pour un administrateur systeme.
     *
     * <p>Le controle porte sur le <strong>createur</strong> et non sur le club :
     * appartenir au meme club ne donne pas le droit de lire les reponses que
     * quelqu'un d'autre a recueillies, et encore moins de fermer son
     * sondage.</p>
     */
    @Transactional(readOnly = true)
    public Survey require(Long id) {
        Survey sondage = surveys.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sondage introuvable"));
        if (estSysadmin()) {
            return sondage;
        }
        Long moi = monId();
        if (sondage.getCreatedBy() == null || !sondage.getCreatedBy().getId().equals(moi)) {
            // « Introuvable » et non « interdit » : dire qu'il existe
            // apprendrait deja quelque chose sur le sondage de quelqu'un
            // d'autre.
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sondage introuvable");
        }
        return sondage;
    }

    /** Les clubs ou la personne peut ecrire un sondage : ceux dont elle est membre. */
    @Transactional(readOnly = true)
    public boolean membreDe(Long clubId) {
        MonitorPrincipal me = currentUser.principal().orElse(null);
        if (me == null) {
            return false;
        }
        return me.isSysadmin() || me.belongsTo(clubId);
    }

    private void exigerAppartenance(Long clubId) {
        if (!membreDe(clubId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Ce club ne vous est pas accessible");
        }
    }

    private boolean estSysadmin() {
        return currentUser.principal().map(MonitorPrincipal::isSysadmin).orElse(false);
    }

    private Long monId() {
        return currentUser.principal().map(MonitorPrincipal::getId).orElse(null);
    }

    /**
     * Un sondage sans controle de club, pour le formulaire de reponse.
     *
     * <p>Repondre n'est pas gerer : un sondage interne s'adresse a qui recoit le
     * lien parmi les personnes connectees, et rien n'oblige un repondant a
     * appartenir au club qui interroge. Le controle de club est donc absent
     * <em>ici et seulement ici</em> — les ecrans de gestion passent tous par
     * {@link #require}.</p>
     */
    @Transactional(readOnly = true)
    public Survey requireSansClub(Long id) {
        return surveys.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sondage introuvable"));
    }

    /**
     * Le sondage designe par un jeton public.
     *
     * <p>Sans controle de club, et c'est voulu : celui qui suit le lien n'a pas
     * de compte. Le jeton <em>est</em> l'autorisation — d'ou sa longueur.</p>
     */
    @Transactional(readOnly = true)
    public Survey parJeton(String jeton) {
        return surveys.findByPublicToken(jeton)
                .filter(Survey::isPublic)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sondage introuvable"));
    }

    @Transactional(readOnly = true)
    public List<SurveyQuestion> questionsDe(Long surveyId) {
        return questions.findBySurveyIdOrderByPositionAsc(surveyId);
    }

    @Transactional(readOnly = true)
    public long nombreDeReponses(Long surveyId) {
        return responses.countBySurveyId(surveyId);
    }

    // --------------------------------------------------------------- ecriture

    @Transactional
    public Survey creer(Club club, String titre, String description,
                        SurveyAudience audience, boolean anonyme,
                        LocalDate ouvertureLe, LocalDate clotureLe, Monitor auteur) {
        exigerAppartenance(club.getId());
        if (titre == null || titre.isBlank()) {
            throw new IllegalArgumentException("Un sondage a besoin d'un titre");
        }
        Survey sondage = new Survey();
        sondage.setClub(club);
        sondage.setCreatedBy(auteur);
        appliquer(sondage, titre, description, audience, anonyme, ouvertureLe, clotureLe);
        return surveys.save(sondage);
    }

    /**
     * Cree le sondage <em>et</em> ses premieres questions, ou rien.
     *
     * <p>Les deux gestes sont dans la meme transaction, et c'est le point : une
     * ligne de question fautive doit annuler la creation. Autrement, une faute
     * de frappe laisserait derriere elle un sondage vide, et l'auteur
     * retaperait tout son formulaire pour en creer un second a cote.</p>
     */
    @Transactional
    public Survey creerAvecQuestions(Club club, String titre, String description,
                                     SurveyAudience audience, boolean anonyme,
                                     LocalDate ouvertureLe, LocalDate clotureLe,
                                     List<Brouillon> brouillons, Monitor auteur) {
        Survey sondage = creer(club, titre, description, audience, anonyme,
                ouvertureLe, clotureLe, auteur);
        ajouterQuestions(sondage.getId(), brouillons);
        return sondage;
    }

    @Transactional
    public Survey modifier(Long id, String titre, String description,
                           SurveyAudience audience, boolean anonyme,
                           LocalDate ouvertureLe, LocalDate clotureLe) {
        Survey sondage = require(id);
        if (titre == null || titre.isBlank()) {
            throw new IllegalArgumentException("Un sondage a besoin d'un titre");
        }
        // L'audience et l'anonymat ne changent plus une fois des reponses
        // recueillies : passer un sondage anonyme en nominatif ne nommerait pas
        // les reponses deja donnees, et melangerait deux promesses differentes
        // dans un meme resultat.
        boolean fige = responses.countBySurveyId(id) > 0;
        appliquer(sondage,
                titre, description,
                fige ? sondage.getAudience() : audience,
                fige ? sondage.isAnonymous() : anonyme,
                ouvertureLe, clotureLe);
        return surveys.save(sondage);
    }

    private void appliquer(Survey sondage, String titre, String description,
                           SurveyAudience audience, boolean anonyme,
                           LocalDate ouvertureLe, LocalDate clotureLe) {
        sondage.setTitle(titre.trim());
        sondage.setDescription(description == null || description.isBlank() ? null : description.trim());
        sondage.setAudience(audience == null ? SurveyAudience.CONNECTES : audience);
        sondage.setAnonymous(anonyme);
        if (ouvertureLe != null && clotureLe != null && clotureLe.isBefore(ouvertureLe)) {
            throw new IllegalArgumentException("La date de clôture précède la date d'ouverture");
        }
        sondage.setOpensOn(ouvertureLe);
        sondage.setClosesOn(clotureLe);

        // Le jeton nait avec le premier sondage public et ne change plus : un
        // lien deja distribue doit continuer a fonctionner. Repasser en interne
        // ne l'efface pas non plus — parJeton() refuse deja tout ce qui n'est
        // pas public.
        if (sondage.isPublic() && sondage.getPublicToken() == null) {
            sondage.setPublicToken(nouveauJeton());
        }
    }

    /** 32 caracteres tires au hasard : le lien seul donne acces au formulaire. */
    private String nouveauJeton() {
        byte[] octets = new byte[24];
        ALEA.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }

    @Transactional
    public void supprimer(Long id) {
        Survey sondage = require(id);
        surveys.delete(sondage);
    }

    // -------------------------------------------------------------- questions

    /**
     * Une question telle que le formulaire la decrit, avant enregistrement.
     *
     * <p>Un seul chemin d'entree pour une question comme pour quinze : le
     * formulaire en envoie toujours une liste, longue d'un element quand il n'y
     * en a qu'une. Deux chemins auraient fini par valider differemment.</p>
     */
    public record Brouillon(QuestionType type, String intitule, String aide,
                            boolean obligatoire, String propositions) {

        /** Un bloc laisse vide n'est pas une erreur : on ne l'enregistre pas. */
        public boolean vide() {
            return intitule == null || intitule.isBlank();
        }
    }

    /**
     * Ajoute les questions decrites, dans l'ordre, a la suite des existantes.
     *
     * <p>Tout ou rien : si un seul bloc est fautif, rien n'est enregistre et le
     * message nomme le bloc en cause. Enregistrer les bons et taire les mauvais
     * laisserait un sondage a moitie ecrit sans que personne sache lesquels
     * manquent.</p>
     *
     * @return le nombre de questions ajoutees
     */
    @Transactional
    public int ajouterQuestions(Long surveyId, List<Brouillon> brouillons) {
        Survey sondage = require(surveyId);
        exigerModifiable(sondage);

        List<Brouillon> retenus = new ArrayList<>();
        for (Brouillon brouillon : brouillons == null ? List.<Brouillon>of() : brouillons) {
            if (!brouillon.vide()) {
                retenus.add(brouillon);
            }
        }
        if (retenus.isEmpty()) {
            return 0;
        }

        // Tout verifier avant d'ecrire quoi que ce soit.
        for (int i = 0; i < retenus.size(); i++) {
            verifier(retenus.get(i), i + 1, retenus.size());
        }

        int rang = (int) questions.countBySurveyId(surveyId);
        for (Brouillon brouillon : retenus) {
            List<String> choix = QuestionType.choix(brouillon.propositions());
            SurveyQuestion question = new SurveyQuestion();
            question.setSurvey(sondage);
            question.setPosition(++rang);
            question.setType(brouillon.type());
            question.setLabel(brouillon.intitule().trim());
            question.setHelp(brouillon.aide() == null || brouillon.aide().isBlank()
                    ? null : brouillon.aide().trim());
            question.setRequired(brouillon.obligatoire());
            question.setChoices(brouillon.type().isAvecChoix() ? String.join("\n", choix) : null);
            questions.save(question);
        }
        return retenus.size();
    }

    /**
     * Verifie un bloc, en le designant par son rang quand il y en a plusieurs.
     *
     * <p>« La question 3 attend des propositions » se retrouve dans le
     * formulaire&nbsp;; « une question est invalide » ne se retrouve nulle
     * part.</p>
     */
    private void verifier(Brouillon brouillon, int rang, int total) {
        String ou = total > 1 ? "Question " + rang + " : " : "";
        if (brouillon.type() == null) {
            throw new IllegalArgumentException(ou + "type de question inconnu.");
        }
        if (brouillon.intitule().length() > 300) {
            throw new IllegalArgumentException(ou + "l'intitulé dépasse 300 caractères.");
        }
        if (brouillon.type().isAvecChoix() && QuestionType.choix(brouillon.propositions()).size() < 2) {
            throw new IllegalArgumentException(ou + "« " + brouillon.intitule().trim()
                    + " » est une question à choix et a besoin d'au moins deux propositions, "
                    + "une par ligne.");
        }
    }

    @Transactional
    public void supprimerQuestion(Long questionId) {
        SurveyQuestion question = exigerQuestion(questionId);
        exigerModifiable(question.getSurvey());
        Long surveyId = question.getSurvey().getId();
        questions.delete(question);
        renumeroter(surveyId);
    }

    /**
     * Monte ou descend une question d'un rang.
     *
     * @param versLeHaut vrai pour monter
     */
    @Transactional
    public void deplacerQuestion(Long questionId, boolean versLeHaut) {
        SurveyQuestion question = exigerQuestion(questionId);
        exigerModifiable(question.getSurvey());

        List<SurveyQuestion> liste = questions.findBySurveyIdOrderByPositionAsc(
                question.getSurvey().getId());
        int index = -1;
        for (int i = 0; i < liste.size(); i++) {
            if (liste.get(i).getId().equals(questionId)) {
                index = i;
            }
        }
        int voisin = versLeHaut ? index - 1 : index + 1;
        if (index < 0 || voisin < 0 || voisin >= liste.size()) {
            return;
        }
        SurveyQuestion autre = liste.get(voisin);
        int rang = question.getPosition();
        question.setPosition(autre.getPosition());
        autre.setPosition(rang);
        questions.save(question);
        questions.save(autre);
    }

    /** Les rangs redeviennent 1, 2, 3 apres une suppression. */
    private void renumeroter(Long surveyId) {
        int rang = 1;
        for (SurveyQuestion question : questions.findBySurveyIdOrderByPositionAsc(surveyId)) {
            question.setPosition(rang++);
            questions.save(question);
        }
    }

    private SurveyQuestion exigerQuestion(Long id) {
        SurveyQuestion question = questions.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Question introuvable"));
        // Par le sondage, et non par le club : c'est le createur qui decide de
        // ses questions, et lui seul.
        require(question.getSurvey().getId());
        return question;
    }

    private void exigerModifiable(Survey sondage) {
        if (!sondage.isModifiable()) {
            throw new IllegalArgumentException(
                    "Ce sondage n'est plus un brouillon : ses questions ne peuvent plus changer.");
        }
    }

    // ------------------------------------------------------------------ etats

    @Transactional
    public void ouvrir(Long id) {
        Survey sondage = require(id);
        if (questions.countBySurveyId(id) == 0) {
            throw new IllegalArgumentException("Un sondage sans question n'a rien à demander");
        }
        sondage.setStatus(SurveyStatus.OUVERT);
        surveys.save(sondage);
    }

    @Transactional
    public void fermer(Long id) {
        Survey sondage = require(id);
        sondage.setStatus(SurveyStatus.FERME);
        surveys.save(sondage);
    }

    /**
     * Ramene un sondage a l'etat de brouillon.
     *
     * <p>Refuse des qu'une reponse existe : le brouillon autorise a changer les
     * questions, et les changer sous des reponses deja donnees rendrait le
     * resultat faux sans que rien ne le montre.</p>
     */
    @Transactional
    public void remettreEnBrouillon(Long id) {
        Survey sondage = require(id);
        if (responses.countBySurveyId(id) > 0) {
            throw new IllegalArgumentException(
                    "Ce sondage a déjà des réponses : ses questions ne peuvent plus rouvrir.");
        }
        sondage.setStatus(SurveyStatus.BROUILLON);
        surveys.save(sondage);
    }

    // -------------------------------------------------------------- reponses

    /** Cette personne a-t-elle deja repondu ? Sans rien apprendre de sa reponse. */
    @Transactional(readOnly = true)
    public boolean aDejaRepondu(Long surveyId, Long monitorId) {
        return participations.findById(new SurveyParticipation.Id(surveyId, monitorId)).isPresent();
    }

    /**
     * Resultat d'une tentative de reponse : creee, ou deja prise en compte.
     *
     * <p>{@code dejaPrise} est vrai quand un second envoi (double-clic, retour
     * arriere) retrouve une participation deja enregistree. Ce n'est pas une
     * erreur metier : la premiere reponse compte, la seconde est un no-op.</p>
     */
    public record ResultatReponse(SurveyResponse reponse, boolean dejaPrise) {
    }

    /**
     * Enregistre une reponse complete.
     *
     * @param valeurs par identifiant de question, les valeurs saisies
     * @param auteur  la personne connectee, ou null pour une reponse publique
     */
    @Transactional
    public ResultatReponse repondre(Survey sondage, Map<Long, List<String>> valeurs, Monitor auteur) {
        if (!sondage.isOuvertMaintenant()) {
            throw new IllegalArgumentException("Ce sondage n'accepte pas de réponse.");
        }
        if (sondage.getAudience() == SurveyAudience.CONNECTES) {
            if (auteur == null) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Ce sondage est réservé aux personnes connectées");
            }
            if (aDejaRepondu(sondage.getId(), auteur.getId())) {
                return new ResultatReponse(null, true);
            }
        }

        List<SurveyQuestion> liste = questions.findBySurveyIdOrderByPositionAsc(sondage.getId());

        // Valider d'abord : une faute de saisie ne doit pas poser de
        // participation (sinon la personne ne pourrait plus reessayer).
        Map<Long, String> retenues = new LinkedHashMap<>();
        for (SurveyQuestion question : liste) {
            List<String> brutes = valeurs.getOrDefault(question.getId(), List.of());
            String valeur = valider(question, brutes);
            if (valeur != null) {
                retenues.put(question.getId(), valeur);
            }
        }

        SurveyResponse reponse = new SurveyResponse();
        reponse.setSurvey(sondage);
        // L'anonymat se joue ici, et nulle part ailleurs : sur un sondage
        // anonyme ou public, aucun auteur n'est ecrit. Il n'y aura donc rien a
        // masquer plus tard, ni a oublier de masquer.
        reponse.setMonitor(sondage.isReellementAnonyme() ? null : auteur);
        responses.save(reponse);

        for (SurveyQuestion question : liste) {
            String valeur = retenues.get(question.getId());
            if (valeur == null) {
                continue;
            }
            SurveyAnswer reponseQuestion = new SurveyAnswer();
            reponseQuestion.setResponse(reponse);
            reponseQuestion.setQuestion(question);
            reponseQuestion.setValue(valeur);
            answers.save(reponseQuestion);
        }

        // La participation en dernier : sa cle primaire bloque le second POST
        // concurrent. Si elle echoue, toute la transaction (reponse comprise)
        // est annulee — le controleur traite alors le cas comme « deja repondu ».
        // Ne pas l'attraper ici : Spring marquerait la transaction en echec
        // et le return « dejaPrise » exploserait au commit.
        if (sondage.getAudience() == SurveyAudience.CONNECTES && auteur != null) {
            participations.save(new SurveyParticipation(sondage.getId(), auteur.getId()));
        }

        prevenirLAuteur(sondage, auteur);
        return new ResultatReponse(reponse, false);
    }

    /**
     * Previent celui qui a ecrit le sondage qu'une reponse vient d'arriver.
     *
     * <h2>Le nom ne part que si le sondage est nominatif</h2>
     * L'anonymat se joue au stockage : un sondage anonyme n'ecrit aucun auteur.
     * Une notification bavarde le deferait par la porte de derriere — « Untel
     * vient de repondre » a 20h03, une seule reponse de plus dans les
     * resultats, et le rapprochement est fait. Le nom n'est donc transmis que
     * lorsque le sondage n'est pas anonyme et que la personne etait connectee.
     *
     * <h2>Un envoi rate n'annule pas la reponse</h2>
     * {@code MailService} avale ses propres echecs, et l'appel est entoure par
     * precaution : la reponse d'un parent ne doit pas se perdre parce que le
     * service d'envoi a hoquete. C'est la meme regle que partout ailleurs —
     * l'e-mail accompagne l'action, il ne la conditionne pas.
     */
    private void prevenirLAuteur(Survey sondage, Monitor auteur) {
        Monitor destinataire = sondage.getCreatedBy();
        if (destinataire == null || destinataire.getEmail() == null) {
            return;
        }
        String nom = sondage.isReellementAnonyme() || auteur == null
                ? null : auteur.getFullName();
        try {
            mailService.sendSurveyAnswer(
                    destinataire.getEmail(),
                    sondage.getTitle(),
                    nom,
                    responses.countBySurveyId(sondage.getId()),
                    properties.getBaseUrl() + "/sondages/" + sondage.getId() + "/resultats");
        } catch (RuntimeException e) {
            log.warn("Notification de reponse au sondage {} non envoyee : {}",
                    sondage.getId(), e.getMessage());
        }
    }

    /**
     * Verifie une valeur saisie et rend ce qu'il faut stocker, ou null si la
     * question est restee vide.
     *
     * <p>Rien de ce qui arrive du formulaire n'est pris pour argent comptant :
     * une valeur cochee doit figurer parmi les propositions de la question. Sans
     * ce controle, une requete fabriquee ecrirait n'importe quel texte dans les
     * resultats — et un resultat faux se lit comme un resultat.</p>
     */
    private String valider(SurveyQuestion question, List<String> brutes) {
        List<String> propres = new ArrayList<>();
        for (String valeur : brutes) {
            if (valeur != null && !valeur.isBlank()) {
                propres.add(valeur.trim());
            }
        }

        if (propres.isEmpty()) {
            if (question.isRequired()) {
                throw new IllegalArgumentException(
                        "« " + question.getLabel() + " » attend une réponse.");
            }
            return null;
        }

        QuestionType type = question.getType();
        if (type.isAvecChoix()) {
            List<String> offerts = question.getChoixListe();
            for (String valeur : propres) {
                if (!offerts.contains(valeur)) {
                    throw new IllegalArgumentException(
                            "Réponse inattendue à « " + question.getLabel() + " ».");
                }
            }
            if (!type.isMultiple() && propres.size() > 1) {
                throw new IllegalArgumentException(
                        "« " + question.getLabel() + " » n'attend qu'une réponse.");
            }
            return String.join("\n", propres);
        }

        String valeur = propres.get(0);
        switch (type) {
            case NOMBRE -> {
                try {
                    Double.parseDouble(valeur.replace(",", "."));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(
                            "« " + question.getLabel() + " » attend un nombre.");
                }
            }
            case DATE -> {
                try {
                    LocalDate.parse(valeur);
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException(
                            "« " + question.getLabel() + " » attend une date.");
                }
            }
            case OUI_NON -> {
                if (!"Oui".equals(valeur) && !"Non".equals(valeur)) {
                    throw new IllegalArgumentException(
                            "« " + question.getLabel() + " » attend oui ou non.");
                }
            }
            default -> {
                // Texte libre : borne a la taille de la colonne, sans quoi la
                // base repondrait a notre place, en SQL brut.
                if (valeur.length() > 4000) {
                    valeur = valeur.substring(0, 4000);
                }
            }
        }
        return valeur;
    }

    // ------------------------------------------------------------- resultats

    /**
     * Palette des tranches de graphique — la meme que les rubriques du menu
     * (Navigation.Couleurs), lisible sur fond clair comme sombre. Ordre fixe pour qu'une meme proposition
     * garde la meme teinte d'une vue a l'autre (tableau, barres, camembert).
     */
    private static final String[] COULEURS_GRAPHIQUE = {
            "#7C3AED", "#2563EB", "#EA580C", "#16A34A",
            "#DB2777", "#0D9488", "#D97706", "#4F46E5"
    };

    /** Une valeur et le nombre de fois qu'elle a ete donnee. */
    public record Compte(String valeur, long combien, int pourcent, String couleur) {

        public String getValeur() {
            return valeur;
        }

        public long getCombien() {
            return combien;
        }

        public int getPourcent() {
            return pourcent;
        }

        public String getCouleur() {
            return couleur;
        }
    }

    /** Ce qu'une question a recolte. */
    public record Synthese(SurveyQuestion question,
                           long repondues,
                           List<Compte> comptes,
                           List<String> textes) {

        public SurveyQuestion getQuestion() {
            return question;
        }

        public long getRepondues() {
            return repondues;
        }

        public List<Compte> getComptes() {
            return comptes;
        }

        public List<String> getTextes() {
            return textes;
        }

        public boolean isComptable() {
            return question.getType().isComptable();
        }

        /**
         * Style CSS {@code conic-gradient} du camembert, ou chaine vide si
         * la question n'est pas comptable.
         */
        public String getCamembertStyle() {
            if (!isComptable() || comptes.isEmpty()) {
                return "";
            }
            long total = 0;
            for (Compte compte : comptes) {
                total += compte.combien();
            }
            if (total == 0) {
                return "conic-gradient(#1d242e 0 100%)";
            }
            StringBuilder css = new StringBuilder("conic-gradient(");
            double debut = 0;
            for (int i = 0; i < comptes.size(); i++) {
                Compte compte = comptes.get(i);
                double fin = debut + (compte.combien() * 100.0 / total);
                if (i > 0) {
                    css.append(", ");
                }
                css.append(compte.couleur()).append(' ')
                        .append(formatPourcent(debut)).append("% ")
                        .append(formatPourcent(fin)).append('%');
                debut = fin;
            }
            return css.append(')').toString();
        }

        private static String formatPourcent(double valeur) {
            return String.format(java.util.Locale.ROOT, "%.2f", valeur);
        }
    }

    /** Les resultats complets d'un sondage. */
    public record Resultats(Survey sondage,
                            List<SurveyQuestion> questions,
                            List<SurveyResponse> reponses,
                            Map<Long, Map<Long, String>> parReponse,
                            List<Synthese> syntheses,
                            List<Monitor> nonRepondants) {

        public Survey getSondage() {
            return sondage;
        }

        public List<SurveyQuestion> getQuestions() {
            return questions;
        }

        public List<SurveyResponse> getReponses() {
            return reponses;
        }

        public List<Synthese> getSyntheses() {
            return syntheses;
        }

        public List<Monitor> getNonRepondants() {
            return nonRepondants;
        }

        public int getNombre() {
            return reponses.size();
        }

        /** La valeur donnee par une reponse a une question, ou une chaine vide. */
        public String valeur(Long responseId, Long questionId) {
            Map<Long, String> ligne = parReponse.get(responseId);
            String valeur = ligne == null ? null : ligne.get(questionId);
            return valeur == null ? "" : valeur.replace("\n", " ; ");
        }
    }

    @Transactional(readOnly = true)
    public Resultats resultats(Long surveyId) {
        Survey sondage = require(surveyId);
        List<SurveyQuestion> liste = questions.findBySurveyIdOrderByPositionAsc(surveyId);
        List<SurveyResponse> lesReponses = responses.findBySurveyIdOrderBySubmittedAtAsc(surveyId);

        // Tout d'un coup, puis regroupe en memoire : une par une, un sondage de
        // trente questions et cent reponses ferait trois mille requetes.
        Map<Long, Map<Long, String>> parReponse = new LinkedHashMap<>();
        Map<Long, List<String>> parQuestion = new LinkedHashMap<>();
        for (SurveyQuestion question : liste) {
            parQuestion.put(question.getId(), new ArrayList<>());
        }
        for (SurveyAnswer reponse : answers.ofSurvey(surveyId)) {
            Long responseId = reponse.getResponse().getId();
            Long questionId = reponse.getQuestion().getId();
            parReponse.computeIfAbsent(responseId, k -> new LinkedHashMap<>())
                    .put(questionId, reponse.getValue());
            List<String> valeurs = parQuestion.get(questionId);
            if (valeurs != null && reponse.getValue() != null) {
                valeurs.addAll(QuestionType.choix(reponse.getValue()));
            }
        }

        List<Synthese> syntheses = new ArrayList<>();
        for (SurveyQuestion question : liste) {
            List<String> valeurs = parQuestion.getOrDefault(question.getId(), List.of());
            syntheses.add(synthetiser(question, valeurs, lesReponses.size()));
        }

        return new Resultats(sondage, liste, lesReponses, parReponse, syntheses,
                nonRepondants(sondage));
    }

    /**
     * La repartition d'une question comptable, ou la liste de ses textes.
     *
     * <p>Les propositions a zero sont gardees : une reponse que personne n'a
     * choisie est une information, et son absence du graphique se lirait comme
     * un oubli.</p>
     */
    private Synthese synthetiser(SurveyQuestion question, List<String> valeurs, int total) {
        List<Compte> comptes = new ArrayList<>();
        List<String> textes = new ArrayList<>();

        if (question.getType().isComptable()) {
            Map<String, Long> tally = new LinkedHashMap<>();
            if (question.getType().isAvecChoix()) {
                for (String choix : question.getChoixListe()) {
                    tally.put(choix, 0L);
                }
            } else {
                tally.put("Oui", 0L);
                tally.put("Non", 0L);
            }
            for (String valeur : valeurs) {
                tally.merge(valeur, 1L, Long::sum);
            }
            long donnees = valeurs.size();
            int rang = 0;
            for (Map.Entry<String, Long> ligne : tally.entrySet()) {
                int pourcent = donnees == 0 ? 0 : (int) Math.round(ligne.getValue() * 100.0 / donnees);
                String couleur = COULEURS_GRAPHIQUE[rang % COULEURS_GRAPHIQUE.length];
                comptes.add(new Compte(ligne.getKey(), ligne.getValue(), pourcent, couleur));
                rang++;
            }
        } else {
            textes.addAll(valeurs);
        }
        long repondues = valeurs.isEmpty() ? 0 : Math.min(total, valeurs.size());
        return new Synthese(question, repondues, comptes, textes);
    }

    /**
     * Qui n'a pas encore repondu.
     *
     * <p>Possible meme sur un sondage anonyme, parce que la participation est
     * enregistree a part. Vide sur un sondage public : un lien ne sait pas qui
     * le suit, et il n'y a donc personne a relancer nommement.</p>
     */
    private List<Monitor> nonRepondants(Survey sondage) {
        if (sondage.getAudience() != SurveyAudience.CONNECTES) {
            return List.of();
        }
        List<Long> deja = participations.monitorsAyantParticipe(sondage.getId());
        List<Monitor> manquants = new ArrayList<>();
        for (Monitor monitor : monitors.findByClubOrderByLastNameAscFirstNameAsc(sondage.getClub())) {
            if (!deja.contains(monitor.getId())) {
                manquants.add(monitor);
            }
        }
        return manquants;
    }
}
