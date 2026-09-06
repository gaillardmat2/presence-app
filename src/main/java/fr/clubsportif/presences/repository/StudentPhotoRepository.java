package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.StudentPhoto;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentPhotoRepository extends JpaRepository<StudentPhoto, Long> {
}
