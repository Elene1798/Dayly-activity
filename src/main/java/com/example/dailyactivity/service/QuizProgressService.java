
package com.example.dailyactivity.service;

import com.example.dailyactivity.model.*;
import com.example.dailyactivity.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class QuizProgressService {

    private final QuizAttemptRepository attemptRepository;
    private final QuizAttemptQuestionRepository attemptQuestionRepository;
    private final QuizAttemptAnswerRepository attemptAnswerRepository;
    private final QuizQuestionProgressRepository questionProgressRepository;
    private final MiniGameService miniGameService;
    private final QuizQuestionService quizQuestionService;
    private final AchievementCheckerService achievementCheckerService;

    public QuizProgressService(
            QuizAttemptRepository attemptRepository,
            QuizAttemptQuestionRepository attemptQuestionRepository,
            QuizAttemptAnswerRepository attemptAnswerRepository,
            QuizQuestionProgressRepository questionProgressRepository,
            MiniGameService miniGameService,
            QuizQuestionService quizQuestionService,
            AchievementCheckerService achievementCheckerService
    ) {
        this.attemptRepository = attemptRepository;
        this.attemptQuestionRepository = attemptQuestionRepository;
        this.attemptAnswerRepository = attemptAnswerRepository;
        this.questionProgressRepository = questionProgressRepository;
        this.miniGameService = miniGameService;
        this.quizQuestionService = quizQuestionService;
        this.achievementCheckerService = achievementCheckerService;
    }

    /**
     * Создаёт новую игровую сессию.
     * Сохраняет именно те вопросы, которые выбрал JavaScript.
     */
    @Transactional
    public String startAttempt(
            User user,
            Long miniGameId,
            String topicName,
            List<Long> questionIds
    ) {
        if (user == null || miniGameId == null
                || topicName == null || questionIds == null
                || questionIds.isEmpty()) {
            throw new IllegalArgumentException("Некорректные данные викторины");
        }

        MiniGame miniGame = miniGameService.findById(miniGameId);

        if (miniGame == null
                || !miniGame.isActive()
                || !"QUIZ".equalsIgnoreCase(miniGame.getGameType())) {
            throw new IllegalArgumentException("Викторина не найдена");
        }

        QuizTopic topic;
        try {
            topic = QuizTopic.valueOf(topicName.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Неизвестная тема викторины");
        }

        // В одной сессии не должно быть повторяющихся вопросов.
        Set<Long> uniqueIds = new HashSet<>(questionIds);

        if (uniqueIds.size() != questionIds.size()) {
            throw new IllegalArgumentException("Вопросы повторяются");
        }

        List<QuizQuestion> selectedQuestions = questionIds.stream()
                .map(quizQuestionService::findById)
                .toList();

        for (QuizQuestion question : selectedQuestions) {
            if (question == null
                    || !question.isActive()
                    || question.getMiniGame() == null
                    || !question.getMiniGame().getId().equals(miniGameId)) {
                throw new IllegalArgumentException("Некорректный вопрос викторины");
            }

            if (topic != QuizTopic.MIXED && question.getTopic() != topic) {
                throw new IllegalArgumentException(
                        "Вопрос не соответствует выбранной теме"
                );
            }
        }

        QuizAttempt attempt = new QuizAttempt();
        attempt.setAttemptToken(UUID.randomUUID().toString());
        attempt.setUser(user);
        attempt.setMiniGame(miniGame);
        attempt.setTopicMode(topic);
        attempt.setTotalQuestions(selectedQuestions.size());

        attemptRepository.save(attempt);

        for (QuizQuestion question : selectedQuestions) {
            attemptQuestionRepository.save(
                    new QuizAttemptQuestion(attempt, question)
            );
        }

        return attempt.getAttemptToken();
    }

    /**
     * Сохраняет ответ.
     * Пустой selectedAnswer означает пропуск вопроса по таймеру.
     *
     * Возвращает:
     * CORRECT, WRONG, ALREADY_ANSWERED или ERROR.
     */
    @Transactional
    public String answer(
            User user,
            String attemptToken,
            Long questionId,
            String selectedAnswer
    ) {
        QuizAttempt attempt = attemptRepository
                .findByAttemptTokenAndUser(attemptToken, user)
                .orElse(null);

        if (attempt == null || attempt.getFinishedAt() != null) {
            return "ERROR";
        }

        QuizQuestion question = quizQuestionService.findById(questionId);

        if (question == null
                || !attemptQuestionRepository.existsByAttemptAndQuestion(
                attempt, question)) {
            return "ERROR";
        }

        if (attemptAnswerRepository.existsByAttemptAndQuestion(
                attempt, question)) {
            return "ALREADY_ANSWERED";
        }

        boolean correct = selectedAnswer != null
                && !selectedAnswer.isBlank()
                && question.getCorrectAnswer() != null
                && question.getCorrectAnswer().trim()
                .equals(selectedAnswer.trim());

        attemptAnswerRepository.save(
                new QuizAttemptAnswer(attempt, question, correct)
        );

        attempt.setAnsweredQuestions(attempt.getAnsweredQuestions() + 1);

        if (correct) {
            attempt.setCorrectAnswers(attempt.getCorrectAnswers() + 1);
            attempt.setCurrentStreak(attempt.getCurrentStreak() + 1);

            if (attempt.getCurrentStreak() > attempt.getMaxStreak()) {
                attempt.setMaxStreak(attempt.getCurrentStreak());
            }

            // Учитываем вопрос в общей статистике только один раз.
            if (!questionProgressRepository.existsByUserAndQuestion_Id(
                    user, questionId)) {

                questionProgressRepository.save(
                        new QuizQuestionProgress(
                                user,
                                question,
                                question.getTopic()
                        )
                );
            }
        } else {
            // Ошибка или пропуск сбрасывает серию.
            attempt.setCurrentStreak(0);
        }

        attemptRepository.save(attempt);

        achievementCheckerService.checkQuizAchievements(
                user,
                attempt.getMaxStreak()
        );

        return correct ? "CORRECT" : "WRONG";
    }

    /**
     * Завершает викторину.
     * Идеальным считается только полностью отвеченный раунд без ошибок.
     */
    @Transactional
    public String finishAttempt(User user, String attemptToken) {

        QuizAttempt attempt = attemptRepository
                .findByAttemptTokenAndUser(attemptToken, user)
                .orElse(null);

        if (attempt == null) {
            return "ERROR";
        }

        // Повторное завершение не меняет статистику.
        if (attempt.getFinishedAt() != null) {
            return attempt.isPerfect() ? "PERFECT" : "FINISHED";
        }

        long answersCount = attemptAnswerRepository.countByAttempt(attempt);

        if (answersCount != attempt.getTotalQuestions()) {
            return "INCOMPLETE";
        }

        boolean perfect = attempt.getCorrectAnswers()
                == attempt.getTotalQuestions();

        attempt.setPerfect(perfect);
        attempt.setFinishedAt(LocalDateTime.now());

        attemptRepository.save(attempt);

        // Повторно проверяем достижения, включая «Легенду».
        achievementCheckerService.checkQuizAchievements(
                user,
                attempt.getMaxStreak()
        );

        return perfect ? "PERFECT" : "FINISHED";
    }
}
