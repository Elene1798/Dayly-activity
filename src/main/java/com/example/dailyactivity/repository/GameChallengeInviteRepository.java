package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.GameChallengeInvite;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GameChallengeInviteRepository extends JpaRepository<GameChallengeInvite, Long> {
    List<GameChallengeInvite> findAllByToUserAndReadFlagFalseOrderByCreatedAtDesc(User toUser);
}