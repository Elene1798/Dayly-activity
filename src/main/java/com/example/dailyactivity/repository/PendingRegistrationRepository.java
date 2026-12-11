
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.PendingRegistration;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PendingRegistrationRepository
        extends JpaRepository<PendingRegistration, Long> {

    Optional<PendingRegistration> findByEmailIgnoreCase(String email);

    Optional<PendingRegistration> findByUsername(String username);

    void deleteByEmailIgnoreCase(String email);
}
