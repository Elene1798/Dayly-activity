package com.example.dailyactivity.model;

public record ChallengeInviteView(
        Long id,
        String fromName,
        Long activityId,
        String activityTitle
) {
}