package com.example.dailyactivity.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "game_challenge_invites")
public class GameChallengeInvite {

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
    private Long gameId;

    @Column(nullable = false, length = 50)
    private String gameType;

    @Column(nullable = false, length = 32)
    private String roomCode;

    @Column(length = 255)
    private String gameTitle;

    @Column(nullable = false)
    private boolean readFlag = false;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    protected GameChallengeInvite() {
    }

    public GameChallengeInvite(User fromUser,
                               User toUser,
                               Long gameId,
                               String gameType,
                               String roomCode,
                               String gameTitle) {
        this.fromUser = fromUser;
        this.toUser = toUser;
        this.gameId = gameId;
        this.gameType = gameType;
        this.roomCode = roomCode;
        this.gameTitle = gameTitle;
    }

    public Long getId() {
        return id;
    }

    public User getFromUser() {
        return fromUser;
    }

    public User getToUser() {
        return toUser;
    }

    public Long getGameId() {
        return gameId;
    }

    public String getGameType() {
        return gameType;
    }

    public String getRoomCode() {
        return roomCode;
    }

    public String getGameTitle() {
        return gameTitle;
    }

    public boolean isReadFlag() {
        return readFlag;
    }

    public void setReadFlag(boolean readFlag) {
        this.readFlag = readFlag;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}