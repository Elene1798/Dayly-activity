package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.MiniGame;
import com.example.dailyactivity.model.QuizQuestion;
import com.example.dailyactivity.model.QuizTopic;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuizQuestionRepository extends JpaRepository<QuizQuestion, Long> {

    List<QuizQuestion> findByMiniGameOrderByIdAsc(MiniGame miniGame);

    List<QuizQuestion> findByMiniGameAndActiveTrue(MiniGame miniGame);

    List<QuizQuestion> findByMiniGameAndTopicAndActiveTrue(MiniGame miniGame, QuizTopic topic);

    List<QuizQuestion> findByMiniGameAndTopicOrderByIdAsc(MiniGame miniGame, QuizTopic topic);

    boolean existsByMiniGameAndQuestionTextIgnoreCase(MiniGame miniGame, String questionText);

    long countByMiniGameAndTopic(MiniGame miniGame, QuizTopic topic);

}