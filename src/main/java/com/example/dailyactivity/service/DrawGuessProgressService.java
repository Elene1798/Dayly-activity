
package com.example.dailyactivity.service;

import com.example.dailyactivity.model.AchievementType;
import com.example.dailyactivity.model.DrawGuessProgress;
import com.example.dailyactivity.model.User;
import com.example.dailyactivity.repository.DrawGuessProgressRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DrawGuessProgressService {

    private final DrawGuessProgressRepository progressRepository;
    private final AchievementService achievementService;

    public DrawGuessProgressService(
            DrawGuessProgressRepository progressRepository,
            AchievementService achievementService
    ) {
        this.progressRepository = progressRepository;
        this.achievementService = achievementService;
    }

    /**
     * Засчитывает одно правильно угаданное слово.
     */
    @Transactional
    public void recordCorrectGuess(User user) {

        if (user == null) {
            return;
        }

        DrawGuessProgress progress = progressRepository
                .findByUser(user)
                .orElseGet(() -> new DrawGuessProgress(user));

        int total = progress.incrementGuessedWords();

        progressRepository.save(progress);

        if (total >= 1) {
            achievementService.award(
                    user,
                    AchievementType.DRAW_FIRST_WORD
            );
        }

        if (total >= 10) {
            achievementService.award(
                    user,
                    AchievementType.DRAW_10_WORDS
            );
        }

        if (total >= 30) {
            achievementService.award(
                    user,
                    AchievementType.DRAW_30_WORDS
            );
        }

        if (total >= 100) {
            achievementService.award(
                    user,
                    AchievementType.DRAW_100_WORDS
            );
        }
    }

    /**
     * Возвращает общее количество угаданных слов.
     */
    @Transactional(readOnly = true)
    public int getTotalGuessedWords(User user) {

        if (user == null) {
            return 0;
        }

        return progressRepository.findByUser(user)
                .map(DrawGuessProgress::getTotalGuessedWords)
                .orElse(0);
    }
}
