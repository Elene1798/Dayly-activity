
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.QuizQuestionProgress;
import com.example.dailyactivity.model.QuizTopic;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuizQuestionProgressRepository
        extends JpaRepository<QuizQuestionProgress, Long> {

    boolean existsByUserAndQuestion_Id(User user, Long questionId);

    long countByUser(User user);

    @Query("""
            select distinct p.topic
            from QuizQuestionProgress p
            where p.user = :user
            """)
    List<QuizTopic> findDistinctTopicsByUser(@Param("user") User user);
}
