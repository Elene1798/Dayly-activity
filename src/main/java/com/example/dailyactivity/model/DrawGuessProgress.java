
package com.example.dailyactivity.model;

import jakarta.persistence.*;

@Entity
@Table(
        name = "draw_guess_progress",
        uniqueConstraints = {
                @UniqueConstraint(columnNames = "user_id")
        }
)
public class DrawGuessProgress {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "user_id",
            nullable = false,
            unique = true
    )
    private User user;

    @Column(name = "total_guessed_words", nullable = false)
    private int totalGuessedWords = 0;

    public DrawGuessProgress() {
    }

    public DrawGuessProgress(User user) {
        this.user = user;
        this.totalGuessedWords = 0;
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public int getTotalGuessedWords() {
        return totalGuessedWords;
    }

    public void setTotalGuessedWords(int totalGuessedWords) {
        this.totalGuessedWords = totalGuessedWords;
    }

    public int incrementGuessedWords() {
        return ++totalGuessedWords;
    }
}
