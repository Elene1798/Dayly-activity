package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.ChallengeInvite;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChallengeInviteRepository extends JpaRepository<ChallengeInvite, Long> {
    List<ChallengeInvite> findAllByToUserAndReadFlagFalseOrderByCreatedAtDesc(User toUser);
}