
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.MiniGame;
import com.example.dailyactivity.model.QuizQuestionCompletion;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuizQuestionCompletionRepository
        extends JpaRepository<QuizQuestionCompletion, Long> {

    boolean existsByUserAndQuestion_Id(User user, Long questionId);

    @Query("""
        SELECT c.question.id
        FROM QuizQuestionCompletion c
        WHERE c.user = :user
          AND c.question.miniGame = :miniGame
        """)
    List<Long> findCompletedQuestionIds(
            @Param("user") User user,
            @Param("miniGame") MiniGame miniGame
    );
}
