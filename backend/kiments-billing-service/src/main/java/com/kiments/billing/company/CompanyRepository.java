package com.kiments.billing.company;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface CompanyRepository extends JpaRepository<Company, UUID> {
    Optional<Company> findBySingletonKey(String singletonKey);

    default Optional<Company> findPrimary() {
        return findBySingletonKey("PRIMARY");
    }
}
