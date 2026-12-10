
package com.example.dailyactivity.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "quiz_question_progress",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_user_quiz_question",
                        columnNames = {"user_id", "question_id"}
                )
        }
)
public class QuizQuestionProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private QuizQuestion question;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private QuizTopic topic;

    @Column(name = "first_correct_at", nullable = false)
    private LocalDateTime firstCorrectAt = LocalDateTime.now();

    public QuizQuestionProgress() {
    }

    public QuizQuestionProgress(
            User user,
            QuizQuestion question,
            QuizTopic topic
    ) {
        this.user = user;
        this.question = question;
        this.topic = topic;
        this.firstCorrectAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public QuizQuestion getQuestion() {
        return question;
    }

    public QuizTopic getTopic() {
        return topic;
    }

    public LocalDateTime getFirstCorrectAt() {
        return firstCorrectAt;
    }
}
