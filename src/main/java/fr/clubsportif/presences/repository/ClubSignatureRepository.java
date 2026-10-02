package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.ClubSignature;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ClubSignatureRepository extends JpaRepository<ClubSignature, Long> {

    Optional<ClubSignature> findByClubId(Long clubId);

    boolean existsByClubId(Long clubId);

    void deleteByClubId(Long clubId);
}
