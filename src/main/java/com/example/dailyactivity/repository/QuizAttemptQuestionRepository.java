
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.QuizAttempt;
import com.example.dailyactivity.model.QuizAttemptQuestion;
import com.example.dailyactivity.model.QuizQuestion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuizAttemptQuestionRepository
        extends JpaRepository<QuizAttemptQuestion, Long> {

    boolean existsByAttemptAndQuestion(
            QuizAttempt attempt,
            QuizQuestion question
    );

    List<QuizAttemptQuestion> findAllByAttempt(QuizAttempt attempt);
}
