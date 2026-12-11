package com.example.dailyactivity.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username;

    @Column
    private String displayName;

    @Column(nullable = false)
    private String password;

    @Column(unique = true, length = 254)
    private String email;

    @Column(nullable = false)
    private boolean emailVerified = false;

    @Column(nullable = false)
    private boolean emailPromptDismissed = false;

    @Column
    private LocalDateTime emailReminderAfter;

    @Column(nullable = false)
    private String role = "USER";

    public User() {
    }

    public User(String username, String password) {
        this.username = username;
        this.password = password;
        this.role = "USER";
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public void setEmailVerified(boolean emailVerified) {
        this.emailVerified = emailVerified;
    }

    public boolean isEmailPromptDismissed() {
        return emailPromptDismissed;
    }

    public void setEmailPromptDismissed(boolean emailPromptDismissed) {
        this.emailPromptDismissed = emailPromptDismissed;
    }

    public LocalDateTime getEmailReminderAfter() {
        return emailReminderAfter;
    }

    public void setEmailReminderAfter(LocalDateTime emailReminderAfter) {
        this.emailReminderAfter = emailReminderAfter;
    }
}