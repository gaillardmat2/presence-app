package fr.clubsportif.presences.service;

import fr.clubsportif.presences.domain.Club;
import fr.clubsportif.presences.domain.SystemSetting;
import fr.clubsportif.presences.repository.SystemSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Parametres systeme. Le seuil d'absences peut etre surcharge club par club ;
 * la valeur globale est reservee au sysadmin.
 */
@Service
public class SettingsService {

    private static final int DEFAULT_ABSENCE_THRESHOLD = 3;
    private static final int DEFAULT_INVITATION_DAYS = 14;
    private static final int DEFAULT_RESET_HOURS = 2;

    private final SystemSettingRepository repository;

    public SettingsService(SystemSettingRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<SystemSetting> all() {
        return repository.findAll();
    }

    @Transactional(readOnly = true)
    public int globalAbsenceThreshold() {
        return readInt(SystemSetting.ABSENCE_THRESHOLD_WEEKS, DEFAULT_ABSENCE_THRESHOLD);
    }

    /** Seuil applicable a un club : sa surcharge si elle existe, sinon le global. */
    @Transactional(readOnly = true)
    public int absenceThreshold(Club club) {
        if (club != null && club.getAbsenceThresholdWeeks() != null && club.getAbsenceThresholdWeeks() > 0) {
            return club.getAbsenceThresholdWeeks();
        }
        return globalAbsenceThreshold();
    }

    @Transactional(readOnly = true)
    public int invitationValidityDays() {
        return readInt(SystemSetting.INVITATION_VALIDITY_DAYS, DEFAULT_INVITATION_DAYS);
    }

    @Transactional(readOnly = true)
    public int resetValidityHours() {
        return readInt(SystemSetting.RESET_VALIDITY_HOURS, DEFAULT_RESET_HOURS);
    }

    @Transactional
    public void put(String key, String value, String description) {
        SystemSetting setting = repository.findByKey(key).orElseGet(() -> {
            SystemSetting created = new SystemSetting();
            created.setKey(key);
            return created;
        });
        setting.setValue(value);
        if (description != null) {
            setting.setDescription(description);
        }
        setting.setUpdatedAt(Instant.now());
        repository.save(setting);
    }

    @Transactional
    public void initDefaults() {
        putIfAbsent(SystemSetting.ABSENCE_THRESHOLD_WEEKS, String.valueOf(DEFAULT_ABSENCE_THRESHOLD),
                "Nombre de seances consecutives sans presence declenchant une alerte");
        putIfAbsent(SystemSetting.INVITATION_VALIDITY_DAYS, String.valueOf(DEFAULT_INVITATION_DAYS),
                "Duree de validite d'un lien d'inscription, en jours");
        putIfAbsent(SystemSetting.RESET_VALIDITY_HOURS, String.valueOf(DEFAULT_RESET_HOURS),
                "Duree de validite d'un lien de reinitialisation de mot de passe, en heures");
    }

    private void putIfAbsent(String key, String value, String description) {
        if (repository.findByKey(key).isEmpty()) {
            put(key, value, description);
        }
    }

    private int readInt(String key, int fallback) {
        return repository.findByKey(key)
                .map(SystemSetting::getValue)
                .map(value -> {
                    try {
                        return Integer.parseInt(value.trim());
                    } catch (NumberFormatException ex) {
                        return fallback;
                    }
                })
                .orElse(fallback);
    }
}
