package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Belt;
import fr.clubsportif.presences.domain.BeltCategory;
import fr.clubsportif.presences.domain.BeltChange;
import fr.clubsportif.presences.domain.Monitor;
import fr.clubsportif.presences.domain.Person;
import fr.clubsportif.presences.domain.Student;
import fr.clubsportif.presences.repository.BeltChangeRepository;
import fr.clubsportif.presences.repository.MonitorRepository;
import fr.clubsportif.presences.repository.PersonRepository;
import fr.clubsportif.presences.repository.StudentRepository;
import fr.clubsportif.presences.security.AccessGuard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * L'identite des gens, et le rattachement des fiches a une meme personne.
 *
 * <h2>Le probleme resolu</h2>
 * Une monitrice du dimanche peut suivre les cours du mardi. Elle avait alors
 * deux fiches sans lien : deux noms a tenir a jour, deux photos, et aucun ecran
 * ne disait qu'il s'agissait de la meme. C'est ce service qui les relie.
 *
 * <h2>Ce qu'il ne fait pas tout seul</h2>
 * Il ne fusionne rien d'office. Decider que deux fiches designent la meme
 * personne est un jugement — deux homonymes existent, et dans un club le pere et
 * le fils portent souvent le meme prenom. Le service <em>signale</em> la
 * ressemblance ; c'est un administrateur qui tranche.
 */
@Service
public class PersonService {

    private final PersonRepository personRepository;
    private final MonitorRepository monitorRepository;
    private final StudentRepository studentRepository;
    private final AccessGuard guard;
    private final BeltChangeRepository beltChangeRepository;

    public PersonService(PersonRepository personRepository,
                         MonitorRepository monitorRepository,
                         StudentRepository studentRepository,
                         AccessGuard guard,
                         BeltChangeRepository beltChangeRepository) {
        this.personRepository = personRepository;
        this.monitorRepository = monitorRepository;
        this.studentRepository = studentRepository;
        this.guard = guard;
        this.beltChangeRepository = beltChangeRepository;
    }

    // ------------------------------------------------------------- creation

    /**
     * Donne une personne a une fiche moniteur qui n'en a pas encore. Appele a la
     * creation, et sur une fiche restauree d'une sauvegarde anterieure a la
     * table {@code person} : dans les deux cas, l'identite est celle de la
     * fiche.
     */
    @Transactional
    public Person ensureFor(Monitor monitor) {
        if (monitor.getPerson() != null) {
            return monitor.getPerson();
        }
        Person person = new Person();
        person.setFirstName(monitor.getFirstName());
        person.setLastName(monitor.getLastName());
        person.setPhone(monitor.getPhone());
        person.setEmail(monitor.getEmail());
        monitor.setPerson(personRepository.save(person));
        return person;
    }

    @Transactional
    public Person ensureFor(Student student) {
        if (student.getPerson() != null) {
            return student.getPerson();
        }
        Person person = new Person();
        person.setFirstName(student.getFirstName());
        person.setLastName(student.getLastName());
        person.setBirthDate(student.getBirthDate());
        person.setPhone(student.getStudentPhone());
        person.setEmail(student.getStudentEmail());
        student.setPerson(personRepository.save(person));
        return person;
    }

    /**
     * Recopie l'identite d'une personne dans toutes les fiches qui la portent.
     *
     * <p>Le nom fait autorite sur la personne, mais reste duplique sur chaque
     * fiche parce que des requetes trient encore dessus. Sans cette propagation,
     * renommer quelqu'un depuis sa fiche moniteur laisserait sa fiche eleve
     * classee sous l'ancien nom dans les listes — une incoherence invisible a
     * l'ecran de la fiche, et visible seulement dans un tri.</p>
     */
    @Transactional
    public void propager(Person person) {
        if (person == null || person.getId() == null) {
            return;
        }
        for (Monitor monitor : monitorRepository.findByPerson_Id(person.getId())) {
            monitor.reprendreIdentite();
            monitorRepository.save(monitor);
        }
        for (Student student : studentRepository.findByPerson_Id(person.getId())) {
            student.reprendreIdentite();
            studentRepository.save(student);
        }
    }

    // ----------------------------------------------------------------- grade

    /**
     * Ecrit le grade d'une personne et note le passage.
     *
     * <h2>Le changement de cursus est explicite</h2>
     * Passer un enfant chez les adultes ne convertit pas sa ceinture : les deux
     * progressions n'ont pas d'equivalence, et une conversion automatique se
     * serait trompee sans que personne ne la valide. Le grade est redemande, et
     * l'ancien reste visible dans l'historique.
     *
     * <h2>Le cursus se deduit de la ceinture</h2>
     * Il etait <em>demande</em>, et deux refus en decoulaient : « indiquez
     * d'abord le cursus », et « cette ceinture n'appartient pas au cursus
     * choisi ». Tous deux tombaient en page d'erreur, sans retour possible vers
     * la fiche — un ecran sans issue pour une saisie de deux listes.
     *
     * <p>Or la question ne se pose pas : <strong>une ceinture ne vit que dans un
     * cursus</strong>, et {@code Belt} le porte. « Ceinture noire » est adulte,
     * quoi que dise l'autre liste. La liste « Cursus » n'est donc plus une
     * donnee a valider : elle <em>filtre</em> l'affichage, et la ceinture
     * choisie decide. Une desynchronisation des deux listes — script non
     * execute, page revenue du cache, retour arriere du navigateur — ne peut
     * plus rien casser, parce qu'il n'y a plus deux versions de la meme
     * information.</p>
     *
     * <p>Sans ceinture, le cursus reste ce qu'on a declare : « suit la
     * progression des enfants, grade pas encore pose » est un etat legitime.</p>
     *
     * <h2>Un seul chemin</h2>
     * La fiche eleve et la fiche moniteur passent toutes deux par ici. Deux
     * chemins d'ecriture pour un meme grade finiraient par ne plus valider la
     * meme chose — la lecon du temps preste.
     *
     * @param contexte la fiche eleve d'ou vient la saisie, ou null
     */
    @Transactional
    public void setBelt(Person person, BeltCategory categorie, Belt grade,
                        Monitor author, Student contexte) {

        if (person == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identite inconnue");
        }
        // La ceinture porte son cursus : c'est elle qui fait foi.
        if (grade != null) {
            categorie = grade.getCategory();
        }

        boolean change = person.getBelt() != grade || person.getBeltCategory() != categorie;
        person.setBeltCategory(categorie);
        person.setBelt(grade);
        personRepository.save(person);

        // Les colonnes des fiches suivent, comme pour le nom : elles restent
        // lisibles seules dans une sauvegarde.
        propager(person);

        if (!change) {
            return;
        }
        BeltChange ligne = new BeltChange();
        ligne.setPerson(person);
        ligne.setStudent(contexte);
        ligne.setBelt(grade);
        ligne.setCategory(categorie);
        ligne.setChangedBy(author);
        ligne.setChangedAt(java.time.Instant.now());
        beltChangeRepository.save(ligne);
    }

    /** Le parcours de la personne, du plus recent au plus ancien. */
    @Transactional(readOnly = true)
    public List<BeltChange> beltHistory(Person person) {
        return person == null ? List.of() : beltChangeRepository.findByPersonOrderByChangedAtDesc(person);
    }

    // ---------------------------------------------------------- rattachement

    /**
     * Declare qu'un eleve et un moniteur sont la meme personne.
     *
     * <p>L'identite retenue est celle du <strong>compte moniteur</strong>, et ce
     * n'est pas arbitraire : c'est elle qui sert a se connecter, elle qui figure
     * dans les journaux de compte, et elle qu'un administrateur a validee en
     * envoyant l'invitation. La fiche eleve garde tout ce qui lui est propre —
     * groupe, jours, responsable legal, notes.</p>
     *
     * <p>La personne devenue orpheline n'est pas supprimee : une ligne inutile
     * ne fait de mal a personne, une suppression en cascade sur une fausse
     * manipulation, si.</p>
     */
    @Transactional
    public void lier(Long studentId, Long monitorId) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Eleve introuvable"));
        guard.requireEditStudentRecord(student.getGroup().getId());

        Monitor monitor = monitorRepository.findById(monitorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Moniteur introuvable"));
        exigeUnClubCommun(monitor);

        Person person = ensureFor(monitor);
        student.setPerson(person);
        student.reprendreIdentite();
        studentRepository.save(student);
    }

    /**
     * Detache une fiche eleve du compte moniteur : elle redevient une personne
     * a part entiere, avec l'identite qu'elle affichait.
     */
    @Transactional
    public void delier(Long studentId) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Eleve introuvable"));
        guard.requireEditStudentRecord(student.getGroup().getId());

        if (student.getPerson() == null) {
            return;
        }
        Person copie = new Person();
        copie.setFirstName(student.getFirstName());
        copie.setLastName(student.getLastName());
        copie.setBirthDate(student.getBirthDate());
        copie.setPhone(student.getStudentPhone());
        copie.setEmail(student.getStudentEmail());
        student.setPerson(personRepository.save(copie));
        studentRepository.save(student);
    }

    // -------------------------------------------------------------- lecture

    /** Le compte moniteur de la meme personne, s'il existe. */
    @Transactional(readOnly = true)
    public Monitor monitorOf(Student student) {
        if (student.getPerson() == null || student.getPerson().getId() == null) {
            return null;
        }
        return monitorRepository.findByPerson_Id(student.getPerson().getId()).stream()
                .findFirst()
                .orElse(null);
    }

    /** Les inscriptions de la meme personne comme eleve. */
    @Transactional(readOnly = true)
    public List<Student> studentsOf(Monitor monitor) {
        if (monitor.getPerson() == null || monitor.getPerson().getId() == null) {
            return List.of();
        }
        return studentRepository.findByPerson_Id(monitor.getPerson().getId());
    }

    /**
     * Comptes moniteurs qui ressemblent a cette fiche eleve : meme nom, et meme
     * date de naissance quand elle est connue des deux cotes. Sert a proposer le
     * rattachement plutot qu'a le decider.
     */
    @Transactional(readOnly = true)
    public List<Monitor> candidats(Student student) {
        List<Monitor> candidats = new ArrayList<>();
        Person repere = student.getPerson();
        if (repere == null) {
            repere = new Person();
            repere.setFirstName(student.getFirstName());
            repere.setLastName(student.getLastName());
            repere.setBirthDate(student.getBirthDate());
        }
        for (Person homonyme : personRepository.findHomonymes(repere.getLastName(), repere.getFirstName())) {
            if (!repere.ressembleA(homonyme)) {
                continue;
            }
            for (Monitor monitor : monitorRepository.findByPerson_Id(homonyme.getId())) {
                if (partageUnClub(monitor, student)) {
                    candidats.add(monitor);
                }
            }
        }
        return candidats;
    }

    /**
     * Relier suppose administrer un club du moniteur. Sans cette verification,
     * l'ecran d'un club permettrait de rattacher une de ses fiches a n'importe
     * quel compte de l'organisation, et d'en lire le nom au passage.
     */
    private void exigeUnClubCommun(Monitor monitor) {
        for (var membership : monitor.getMemberships()) {
            if (guard.canAccessClub(membership.getClubId())) {
                return;
            }
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Ce moniteur ne releve d'aucun club que vous administrez");
    }

    private boolean partageUnClub(Monitor monitor, Student student) {
        Long clubId = student.getGroup() == null || student.getGroup().getClub() == null
                ? null
                : student.getGroup().getClub().getId();
        if (clubId == null) {
            return false;
        }
        return monitor.belongsTo(clubId);
    }
}
