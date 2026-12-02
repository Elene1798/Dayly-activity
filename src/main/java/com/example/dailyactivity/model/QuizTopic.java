package com.example.dailyactivity.model;

    public enum QuizTopic {
        FLAGS("🚩 Флаги"),
        CAPITALS("🏛️ Столицы"),
        TEXTS("📖 Тексты");

        private final String label;

        QuizTopic(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

