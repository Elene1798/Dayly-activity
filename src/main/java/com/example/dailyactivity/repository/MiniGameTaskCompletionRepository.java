
package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.MiniGame;
import com.example.dailyactivity.model.MiniGameTaskCompletion;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MiniGameTaskCompletionRepository
        extends JpaRepository<MiniGameTaskCompletion, Long> {

    boolean existsByUserAndTaskId(User user, Long taskId);
    boolean existsByUserAndTask_Id(User user, Long taskId);

    Optional<MiniGameTaskCompletion> findByUserAndTaskId(
            User user,
            Long taskId
    );

    List<MiniGameTaskCompletion> findByUserAndTask_MiniGame_Id(
            User user,
            Long miniGameId
    );

    // В MiniGameTaskCompletionRepository.java

    @Query("SELECT c.task.id FROM MiniGameTaskCompletion c WHERE c.user = :user AND c.task.miniGame = :miniGame")
    List<Long> findCompletedTaskIdsByUserAndMiniGame(@Param("user") User user, @Param("miniGame") MiniGame miniGame);
}