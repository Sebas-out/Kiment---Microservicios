package com.kiments.billing.worker;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.Optional;
public interface SunatCircuitRepository extends JpaRepository<SunatCircuit,String> {
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select c from SunatCircuit c where c.circuitKey=:key")
 Optional<SunatCircuit> lock(String key);
}
