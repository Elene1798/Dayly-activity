package com.example.dailyactivity.model;

public enum QuizTopic {
    FLAGS("🚩 Флаги"),
    CAPITALS("🏛️ Столицы"),
    TEXTS("📖 Книги"),
    NATURE("🌿 Природа"),
    SPORT("⚽ Спорт"),
    MUSIC("🎵 Музыка"),
    CARTOONS("📺 Мультфильмы"),
    MOVIES("🎬 Фильмы и сериалы"),
    MIXED("🎲 Ассорти");

    private final String label;

    QuizTopic(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}