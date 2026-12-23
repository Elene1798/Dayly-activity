package com.example.dailyactivity.repository;

import com.example.dailyactivity.model.Activity;
import com.example.dailyactivity.model.Favorite;
import com.example.dailyactivity.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FavoriteRepository extends JpaRepository<Favorite, Long> {

    Optional<Favorite> findByUserAndActivity(User user, Activity activity);

    List<Favorite> findByUser(User user);

    void deleteByActivity(Activity activity);

    @Modifying
    @Query("DELETE FROM Favorite f WHERE f.user = :user AND f.activity = :activity")
    int deleteAllByUserAndActivity(@Param("user") User user, @Param("activity") Activity activity);
}