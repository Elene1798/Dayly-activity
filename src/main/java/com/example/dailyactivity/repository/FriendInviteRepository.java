package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.FriendInvite;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface FriendInviteRepository extends JpaRepository<FriendInvite, Long> {
    Optional<FriendInvite> findByOwner(User owner);
    Optional<FriendInvite> findByCode(String code);
}