package com.example.dailyactivity.dto;

import com.example.dailyactivity.model.QuizQuestion;

public record QuizQuestionDto(
        Long id,
        String topic,
        String questionText,
        String correctAnswer,
        String wrong1,
        String wrong2,
        String wrong3,
        String imageUrl,
        String imageFile,
        String explanation
) {
    public static QuizQuestionDto from(QuizQuestion q) {
        return new QuizQuestionDto(
                q.getId(),
                q.getTopic().name(),
                q.getQuestionText(),
                q.getCorrectAnswer(),
                q.getWrong1(),
                q.getWrong2(),
                q.getWrong3(),
                q.getImageUrl(),
                q.getImageFile(),
                q.getExplanation()
        );
    }
}