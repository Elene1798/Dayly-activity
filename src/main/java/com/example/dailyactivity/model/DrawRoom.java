package com.example.dailyactivity.model;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class DrawRoom {

    private final String roomId;

    // Порядок подключения игроков определяет очередь художников.
    private final List<String> playerSessionIds = new ArrayList<>();

    private String painterSessionId;
    private String currentWord;

    private boolean paused = false;
    private boolean roundActive = false;

    private int remainingSeconds = 90;
    private long roundEndsAtMillis = 0;
    private long roundVersion = 0;

    // Слова, уже использованные в этой комнате.
    private final Set<String> usedWords = new LinkedHashSet<>();

    public DrawRoom(String roomId) {
        this.roomId = roomId;
    }

    public String getRoomId() {
        return roomId;
    }

    public List<String> getPlayerSessionIds() {
        return new ArrayList<>(playerSessionIds);
    }

    public String getPainterSessionId() {
        return painterSessionId;
    }

    public void setPainterSessionId(String painterSessionId) {
        this.painterSessionId = painterSessionId;
    }

    public String getCurrentWord() {
        return currentWord;
    }

    public void setCurrentWord(String currentWord) {
        this.currentWord = currentWord;
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public boolean isRoundActive() {
        return roundActive;
    }

    public void setRoundActive(boolean roundActive) {
        this.roundActive = roundActive;
    }

    public int getRemainingSeconds() {
        return remainingSeconds;
    }

    public void setRemainingSeconds(int remainingSeconds) {
        this.remainingSeconds = remainingSeconds;
    }

    public long getRoundEndsAtMillis() {
        return roundEndsAtMillis;
    }

    public void setRoundEndsAtMillis(long roundEndsAtMillis) {
        this.roundEndsAtMillis = roundEndsAtMillis;
    }

    public long nextRoundVersion() {
        return ++roundVersion;
    }

    public long getRoundVersion() {
        return roundVersion;
    }

    public Set<String> getUsedWords() {
        return usedWords;
    }

    public boolean addPlayer(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }

        if (playerSessionIds.contains(sessionId)) {
            return true;
        }

        if (playerSessionIds.size() >= 6) {
            return false;
        }

        playerSessionIds.add(sessionId);
        return true;
    }

    public boolean removePlayer(String sessionId) {
        return playerSessionIds.remove(sessionId);
    }

    public boolean containsPlayer(String sessionId) {
        return playerSessionIds.contains(sessionId);
    }

    public int getPlayerCount() {
        return playerSessionIds.size();
    }

    public boolean isFull() {
        return playerSessionIds.size() >= 6;
    }

    public boolean canStartGame() {
        return playerSessionIds.size() >= 2;
    }

    public boolean hasPainter() {
        return painterSessionId != null
                && playerSessionIds.contains(painterSessionId);
    }

    /**
     * Выбирает следующего художника по кругу.
     * Если текущего художника уже нет в комнате,
     * выбирает первого доступного игрока.
     */
    public String moveToNextPainter() {
        if (playerSessionIds.isEmpty()) {
            painterSessionId = null;
            return null;
        }

        int currentIndex = playerSessionIds.indexOf(painterSessionId);

        int nextIndex = currentIndex < 0
                ? 0
                : (currentIndex + 1) % playerSessionIds.size();

        painterSessionId = playerSessionIds.get(nextIndex);

        return painterSessionId;
    }

    public List<String> getGuessers() {
        List<String> guessers = new ArrayList<>();

        for (String playerId : playerSessionIds) {
            if (!playerId.equals(painterSessionId)) {
                guessers.add(playerId);
            }
        }

        return guessers;
    }
}