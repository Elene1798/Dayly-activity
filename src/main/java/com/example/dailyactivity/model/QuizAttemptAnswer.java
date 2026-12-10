
package com.example.dailyactivity.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "quiz_attempt_answers",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_attempt_answer_question",
                        columnNames = {"attempt_id", "question_id"}
                )
        }
)
public class QuizAttemptAnswer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attempt_id", nullable = false)
    private QuizAttempt attempt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private QuizQuestion question;

    @Column(name = "is_correct", nullable = false)
    private boolean correct;

    @Column(name = "answered_at", nullable = false)
    private LocalDateTime answeredAt = LocalDateTime.now();

    public QuizAttemptAnswer() {
    }

    public QuizAttemptAnswer(
            QuizAttempt attempt,
            QuizQuestion question,
            boolean correct
    ) {
        this.attempt = attempt;
        this.question = question;
        this.correct = correct;
        this.answeredAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public QuizAttempt getAttempt() {
        return attempt;
    }

    public QuizQuestion getQuestion() {
        return question;
    }

    public boolean isCorrect() {
        return correct;
    }

    public LocalDateTime getAnsweredAt() {
        return answeredAt;
    }
}
