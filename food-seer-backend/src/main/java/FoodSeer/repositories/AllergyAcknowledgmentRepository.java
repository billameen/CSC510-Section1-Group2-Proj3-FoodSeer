package FoodSeer.repositories;

import FoodSeer.entity.AllergyAcknowledgment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AllergyAcknowledgmentRepository
        extends JpaRepository<AllergyAcknowledgment, Long> {

    Optional<AllergyAcknowledgment> findByOrderIdAndActorRole(
            Long orderId, String actorRole);

    boolean existsByOrderIdAndActorRole(
            Long orderId, String actorRole);

    /**
     * Every acknowledgment for the given orders, for the Command Center board.
     *
     * @param orderIds
     *            the orders
     * @return their acknowledgments
     */
    java.util.List<AllergyAcknowledgment> findByOrderIdIn(java.util.Collection<Long> orderIds);
}
