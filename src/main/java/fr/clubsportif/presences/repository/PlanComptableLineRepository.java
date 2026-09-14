package fr.clubsportif.presences.repository;

import fr.clubsportif.presences.domain.CashCategory;
import fr.clubsportif.presences.domain.PlanComptableLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlanComptableLineRepository extends JpaRepository<PlanComptableLine, Long> {

    List<PlanComptableLine> findByCategoryOrderByLabelAsc(CashCategory category);

    List<PlanComptableLine> findAllByOrderByCategoryAscLabelAsc();
}
