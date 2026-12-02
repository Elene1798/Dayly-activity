package com.example.dailyactivity.service;

import com.example.dailyactivity.model.MiniGame;
import com.example.dailyactivity.model.QuizQuestion;
import com.example.dailyactivity.model.QuizTopic;
import com.example.dailyactivity.repository.QuizQuestionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Service
public class QuizQuestionService {

    private final QuizQuestionRepository repository;
    private final FileStorageService fileStorageService;

    public QuizQuestionService(QuizQuestionRepository repository,
                               FileStorageService fileStorageService) {
        this.repository = repository;
        this.fileStorageService = fileStorageService;
    }

    public List<QuizQuestion> findByMiniGame(MiniGame miniGame) {
        return repository.findByMiniGameOrderByIdAsc(miniGame);
    }

    public List<QuizQuestion> findByMiniGame(MiniGame miniGame, QuizTopic topic) {
        if (topic == null) {
            return repository.findByMiniGameOrderByIdAsc(miniGame);
        }
        return repository.findByMiniGameAndTopicOrderByIdAsc(miniGame, topic);
    }

    public List<QuizQuestion> findActiveByMiniGame(MiniGame miniGame) {
        return repository.findByMiniGameAndActiveTrue(miniGame);
    }

    public QuizQuestion findById(Long id) {
        return repository.findById(id).orElse(null);
    }

    @Transactional
    public QuizQuestion save(QuizQuestion q, MultipartFile image) {
        if (image != null && !image.isEmpty()) {
            String filename = fileStorageService.save(image, "quiz");
            q.setImageFile(filename);
            q.setImageUrl(null);
        }
        return repository.save(q);
    }

    @Transactional
    public void delete(Long id) {
        repository.deleteById(id);
    }

    public long countByTopic(MiniGame miniGame, QuizTopic topic) {
        return repository.countByMiniGameAndTopic(miniGame, topic);
    }

    public boolean isDuplicate(MiniGame miniGame, String questionText, Long excludeId) {
        List<QuizQuestion> all = repository.findByMiniGameOrderByIdAsc(miniGame);
        return all.stream()
                .filter(q -> excludeId == null || !q.getId().equals(excludeId))
                .anyMatch(q -> q.getQuestionText().equalsIgnoreCase(questionText.trim()));
    }
}