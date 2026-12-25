package com.example.dailyactivity.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "challenge_invites")
public class ChallengeInvite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_user_id", nullable = false)
    private User fromUser;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_user_id", nullable = false)
    private User toUser;

    @Column(nullable = false)
    private Long activityId;

    @Column(nullable = false, length = 200)
    private String activityTitle;

    @Column(nullable = false)
    private boolean readFlag = false;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public ChallengeInvite() {
    }

    public ChallengeInvite(User fromUser, User toUser, Long activityId, String activityTitle) {
        this.fromUser = fromUser;
        this.toUser = toUser;
        this.activityId = activityId;
        this.activityTitle = activityTitle;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public User getFromUser() { return fromUser; }
    public User getToUser() { return toUser; }
    public Long getActivityId() { return activityId; }
    public String getActivityTitle() { return activityTitle; }
    public boolean isReadFlag() { return readFlag; }
    public void setReadFlag(boolean readFlag) { this.readFlag = readFlag; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}