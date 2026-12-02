package com.example.dailyactivity.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "quiz_question")
public class QuizQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mini_game_id", nullable = false)
    private MiniGame miniGame;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private QuizTopic topic;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String questionText;

    @Column(nullable = false, length = 500)
    private String correctAnswer;

    @Column(length = 500)
    private String wrong1;

    @Column(length = 500)
    private String wrong2;

    @Column(length = 500)
    private String wrong3;

    @Column(length = 1000)
    private String imageUrl;

    @Column(length = 255)
    private String imageFile;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(nullable = false)
    private boolean active = true;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public QuizQuestion() {
    }

    public QuizQuestion(MiniGame miniGame, QuizTopic topic,
                        String questionText, String correctAnswer) {
        this.miniGame = miniGame;
        this.topic = topic;
        this.questionText = questionText;
        this.correctAnswer = correctAnswer;
    }

    // геттеры/сеттеры — все
    public Long getId() { return id; }

    public MiniGame getMiniGame() { return miniGame; }
    public void setMiniGame(MiniGame miniGame) { this.miniGame = miniGame; }

    public QuizTopic getTopic() { return topic; }
    public void setTopic(QuizTopic topic) { this.topic = topic; }

    public String getQuestionText() { return questionText; }
    public void setQuestionText(String questionText) { this.questionText = questionText; }

    public String getCorrectAnswer() { return correctAnswer; }
    public void setCorrectAnswer(String correctAnswer) { this.correctAnswer = correctAnswer; }

    public String getWrong1() { return wrong1; }
    public void setWrong1(String wrong1) { this.wrong1 = wrong1; }

    public String getWrong2() { return wrong2; }
    public void setWrong2(String wrong2) { this.wrong2 = wrong2; }

    public String getWrong3() { return wrong3; }
    public void setWrong3(String wrong3) { this.wrong3 = wrong3; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public String getImageFile() { return imageFile; }
    public void setImageFile(String imageFile) { this.imageFile = imageFile; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}