
package com.example.dailyactivity.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "quiz_question_completions",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_user_quiz_question",
                        columnNames = {"user_id", "quiz_question_id"}
                )
        }
)
public class QuizQuestionCompletion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quiz_question_id", nullable = false)
    private QuizQuestion question;

    @Column(name = "completed_at", nullable = false)
    private LocalDateTime completedAt;

    public QuizQuestionCompletion() {
    }

    public QuizQuestionCompletion(
            User user,
            QuizQuestion question,
            LocalDateTime completedAt
    ) {
        this.user = user;
        this.question = question;
        this.completedAt = completedAt;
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

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }
}
