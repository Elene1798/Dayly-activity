
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.QuizAttempt;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long> {

    Optional<QuizAttempt> findByAttemptTokenAndUser(
            String attemptToken,
            User user
    );

    long countByUserAndPerfectTrue(User user);

    long countByUserAndTotalQuestionsAndPerfectTrue(
            User user,
            int totalQuestions
    );
}
