package com.kiments.salescustomers.sales.repository;
import com.kiments.salescustomers.sales.domain.SaleCancellation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface SaleCancellationRepository extends JpaRepository<SaleCancellation,UUID>{
 Optional<SaleCancellation> findBySaleId(UUID saleId);
 boolean existsBySaleIdAndStateNot(UUID saleId,SaleCancellation.State state);
}
