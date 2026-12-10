
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.QuizAttempt;
import com.example.dailyactivity.model.QuizAttemptAnswer;
import com.example.dailyactivity.model.QuizQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

public interface QuizAttemptAnswerRepository
        extends JpaRepository<QuizAttemptAnswer, Long> {

    boolean existsByAttemptAndQuestion(
            QuizAttempt attempt,
            QuizQuestion question
    );

    long countByAttempt(QuizAttempt attempt);
}
