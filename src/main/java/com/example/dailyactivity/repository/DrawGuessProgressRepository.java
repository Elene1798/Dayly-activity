
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.DrawGuessProgress;
import com.example.dailyactivity.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface DrawGuessProgressRepository
        extends JpaRepository<DrawGuessProgress, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DrawGuessProgress> findByUser(User user);
}
