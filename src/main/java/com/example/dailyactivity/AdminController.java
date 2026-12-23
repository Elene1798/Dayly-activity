package com.example.dailyactivity;

import com.example.dailyactivity.model.*;
import com.example.dailyactivity.repository.ActivityRepository;
import com.example.dailyactivity.repository.DailyRecommendationRepository;
import com.example.dailyactivity.repository.SpyLocationRepository;
import com.example.dailyactivity.service.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin")
public class AdminController {

    private final ActivityRepository activityRepository;
    private final MiniGameService miniGameService;
    private final MiniGameTaskService miniGameTaskService;
    private final AdventService adventService;
    private final DailyRecommendationRepository dailyRecommendationRepository;
    private final PuzzleService puzzleService;
    private final ActivityService activityService;
    private final SpyLocationRepository spyLocationRepository;
    private final QuizQuestionService quizQuestionService;


    public AdminController(
            ActivityRepository activityRepository,
            MiniGameService miniGameService,
            MiniGameTaskService miniGameTaskService,
            AdventService adventService,
            DailyRecommendationRepository dailyRecommendationRepository,
            PuzzleService puzzleService,
            ActivityService activityService,
            SpyLocationRepository spyLocationRepository,
            QuizQuestionService quizQuestionService
    ) {
        this.activityRepository = activityRepository;
        this.miniGameService = miniGameService;
        this.miniGameTaskService = miniGameTaskService;
        this.adventService = adventService;
        this.dailyRecommendationRepository = dailyRecommendationRepository;
        this.puzzleService = puzzleService;
        this.activityService = activityService;
        this.spyLocationRepository = spyLocationRepository;
        this.quizQuestionService = quizQuestionService;

    }

    // =========================================================
    //  ГЛАВНАЯ АДМИНКИ
    // =========================================================

    @GetMapping
    public String adminPage(Model model) {
        model.addAttribute("activities", activityRepository.findAll());
        model.addAttribute("miniGames", miniGameService.findAll());

        // Адвент
        model.addAttribute("adventActivities", adventService.getAllActivities());
        model.addAttribute("adventSeasons", AdventSeason.values());

        Map<AdventSeason, Long> counts = new EnumMap<>(AdventSeason.class);
        for (AdventSeason s : AdventSeason.values()) {
            counts.put(s, adventService.countBySeason(s));
        }
        model.addAttribute("adventSeasonCounts", counts);

        model.addAttribute(
                "currentSeason",
                AdventSeason.fromMonth(LocalDate.now().getMonthValue())
        );

        return "admin";
    }

    // =========================================================
    //  ОБЫЧНЫЕ ЗАНЯТИЯ (без изменений)
    // =========================================================

    @PostMapping("/add")
    public String addActivity(
            @RequestParam String title,
            @RequestParam String description,
            @RequestParam String category,
            @RequestParam int duration,
            @RequestParam String location,
            @RequestParam(required = false) String instructions,
            @RequestParam(required = false) String benefit,
            @RequestParam(required = false) String interestingFact,
            @RequestParam(required = false) String imageUrl,
            @RequestParam(required = false) String linkUrl,
            @RequestParam(required = false) String videoUrl,
            @RequestParam(value = "image", required = false) MultipartFile image
    ) {
        String normalizedInstructions = normalizeChecklistInstructions(instructions);
        Activity activity = new Activity(
                title, description, category, duration, location,
                normalizedInstructions, benefit, interestingFact,
                imageUrl, linkUrl, videoUrl
        );

        activityService.save(activity, image);



        return "redirect:/admin?activitySuccess=added";
    }

    @GetMapping("/edit/{id}")
    public String editPage(@PathVariable Long id, Model model) {
        Activity activity = activityRepository.findById(id).orElse(null);
        if (activity == null) return "redirect:/admin";
        model.addAttribute("activity", activity);
        model.addAttribute("miniGames", miniGameService.findActive());
        return "admin-edit";
    }

    @PostMapping("/edit/{id}")
    public String editActivity(
            @PathVariable Long id,
            @RequestParam String title,
            @RequestParam String description,
            @RequestParam String category,
            @RequestParam int duration,
            @RequestParam String location,
            @RequestParam(required = false) String instructions,
            @RequestParam(required = false) String benefit,
            @RequestParam(required = false) String interestingFact,
            @RequestParam(required = false) String imageUrl,
            @RequestParam(required = false) String linkUrl,
            @RequestParam(required = false) String videoUrl,
            @RequestParam(required = false) Long miniGameId,
            @RequestParam(value = "image", required = false) MultipartFile image
    ) {
        Activity activity = activityRepository.findById(id).orElse(null);
        if (activity == null) return "redirect:/admin";

        activity.setTitle(title);
        activity.setDescription(description);
        activity.setCategory(category);
        activity.setDuration(duration);
        activity.setLocation(location);
        activity.setInstructions(instructions);
        activity.setBenefit(benefit);
        activity.setInterestingFact(interestingFact);
        activity.setImageUrl(imageUrl);
        activity.setLinkUrl(linkUrl);
        activity.setVideoUrl(videoUrl);
        activity.setInstructions(normalizeChecklistInstructions(instructions));

        if (miniGameId != null) {
            MiniGame miniGame = miniGameService.findById(miniGameId);
            activity.setMiniGame(miniGame);
        } else {
            activity.setMiniGame(null);
        }

        activityService.save(activity, image);



        return "redirect:/admin?activitySuccess=edited";
    }

    @PostMapping("/delete/{id}")
    public String deleteActivity(@PathVariable Long id) {
        activityService.delete(id);
        return "redirect:/admin?activitySuccess=deleted";
    }

    // =========================================================
    //  МИНИ-ИГРЫ (без изменений)
    // =========================================================

    @PostMapping("/mini-game/add")
    public String addMiniGame(
            @RequestParam String title,
            @RequestParam(required = false) String description,
            @RequestParam String gameType,
            @RequestParam String category,
            @RequestParam(required = false) Integer duration,
            @RequestParam(required = false) String instructions,
            @RequestParam(defaultValue = "false") boolean addToActivityCard
    ) {
        MiniGame miniGame = new MiniGame(
                title, description, gameType, category, duration, instructions
        );
        miniGame.setAddToActivityCard(addToActivityCard);
        miniGameService.save(miniGame);
        return "redirect:/admin";
    }

    @PostMapping("/mini-game/delete/{id}")
    public String deleteMiniGame(@PathVariable Long id) {
        miniGameService.delete(id);
        return "redirect:/admin";
    }

    @PostMapping("/mini-game/edit/{id}")
    public String editMiniGame(
            @PathVariable Long id,
            @RequestParam String title,
            @RequestParam(required = false) String description,
            @RequestParam String gameType,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Integer duration,
            @RequestParam(required = false) String instructions,
            @RequestParam(defaultValue = "false") boolean active,
            @RequestParam(defaultValue = "false") boolean addToActivityCard
    ) {
        MiniGame miniGame = miniGameService.findById(id);

        if (miniGame != null) {
            miniGame.setTitle(title);
            miniGame.setDescription(description);
            miniGame.setGameType(gameType);

            if (category != null && !category.isBlank()) {
                miniGame.setCategory(category);
            }

            if (duration != null && duration > 0) {
                miniGame.setDuration(duration);
            }

            miniGame.setInstructions(instructions);
            miniGame.setActive(active);
            miniGame.setAddToActivityCard(addToActivityCard);

            miniGameService.save(miniGame);
        }

        return "redirect:/admin";
    }

    @GetMapping("/mini-game/{id}/tasks")
    public String miniGameTasks(
            @PathVariable Long id,
            Model model
    ) {
        MiniGame miniGame = miniGameService.findById(id);

        if (miniGame == null) {
            return "redirect:/admin";
        }

        model.addAttribute("miniGame", miniGame);
        model.addAttribute("tasks", miniGameTaskService.findAllByGame(miniGame));

        return "admin-mini-game-tasks";
    }

    @PostMapping("/mini-game/{id}/tasks/add")
    public String addMiniGameTask(
            @PathVariable Long id,
            @RequestParam String content,
            @RequestParam(required = false) String answer,
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) String imageUrl
    ) {
        MiniGame miniGame = miniGameService.findById(id);

        if (miniGame != null) {

            if ("CROCODILE".equalsIgnoreCase(miniGame.getGameType())
                    || "DRAW_AND_GUESS".equalsIgnoreCase(miniGame.getGameType())) {
                answer = content;
            }

            MiniGameTask task = new MiniGameTask(miniGame, content, answer);

            task.setDifficulty(difficulty);
            task.setTaskType(taskType);
            task.setImageUrl(imageUrl);

            miniGameTaskService.save(task);

        }


        return "redirect:/admin/mini-game/" + id + "/tasks";
    }

    @PostMapping("/mini-game/task/delete/{id}")
    public String deleteMiniGameTask(@PathVariable Long id) {
        MiniGameTask task = miniGameTaskService.findById(id);

        if (task == null) {
            return "redirect:/admin";
        }

        Long miniGameId = task.getMiniGame().getId();
        miniGameTaskService.delete(id);

        return "redirect:/admin/mini-game/" + miniGameId + "/tasks";
    }

    @PostMapping("/mini-game/task/edit/{id}")
    public String editMiniGameTask(
            @PathVariable Long id,
            @RequestParam String content,
            @RequestParam(required = false) String answer,
            @RequestParam(required = false) String difficulty,
            @RequestParam(required = false) String taskType,
            @RequestParam(required = false) String imageUrl,
            @RequestParam(defaultValue = "false") boolean active
    ) {
        MiniGameTask task = miniGameTaskService.findById(id);

        if (task != null) {

            if ("CROCODILE".equalsIgnoreCase(task.getMiniGame().getGameType())
                    || "DRAW_AND_GUESS".equalsIgnoreCase(task.getMiniGame().getGameType())) {
                answer = content;
            }

            task.setContent(content);
            task.setAnswer(answer);
            task.setDifficulty(difficulty);
            task.setTaskType(taskType);
            task.setImageUrl(imageUrl);
            task.setActive(active);

            miniGameTaskService.save(task);

            return "redirect:/admin/mini-game/"
                    + task.getMiniGame().getId()
                    + "/tasks";
        }

        return "redirect:/admin";
    }

    // =========================================================
    //  АДВЕНТ-АКТИВНОСТИ
    // =========================================================

    @PostMapping("/advent/add")
    public String addAdventActivity(
            @RequestParam String season,
            @RequestParam String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String instructions,
            @RequestParam(required = false) String icon,
            @RequestParam(required = false) String imageUrl,
            @RequestParam(required = false) String videoUrl,
            @RequestParam(required = false) String linkUrl,
            @RequestParam(defaultValue = "false") boolean special,
            @RequestParam(required = false) Integer specialDay,
            @RequestParam(value = "image", required = false) MultipartFile image
    ) {
        AdventSeason adventSeason;
        try {
            adventSeason = AdventSeason.valueOf(season);
        } catch (Exception e) {
            return "redirect:/admin?adventError=bad-season";
        }

        AdventActivity activity = new AdventActivity(adventSeason, title);
        activity.setDescription(blankToNull(description));
        activity.setInstructions(blankToNull(instructions));
        activity.setIcon(blankToNull(icon));
        activity.setImageUrl(blankToNull(imageUrl));
        activity.setVideoUrl(blankToNull(videoUrl));
        activity.setLinkUrl(blankToNull(linkUrl));
        activity.setSpecial(special);

        if (special) {
            if (specialDay == null || specialDay < 1 || specialDay > 31) {
                return "redirect:/admin?adventError=special-day-required";
            }

            int year = LocalDate.now().getYear();
            int daysInMonth = java.time.YearMonth
                    .of(year, adventSeason.getMonth())
                    .lengthOfMonth();

            if (specialDay > daysInMonth) {
                return "redirect:/admin?adventError=day-outside-month";
            }

            activity.setSpecialDay(specialDay);
        } else {
            activity.setSpecialDay(null);
        }

        adventService.save(activity, image);

        return "redirect:/admin?adventSuccess=added";
    }

    @PostMapping("/advent/edit/{id}")
    public String editAdventActivity(
            @PathVariable Long id,
            @RequestParam String season,
            @RequestParam String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String instructions,
            @RequestParam(required = false) String icon,
            @RequestParam(required = false) String imageUrl,
            @RequestParam(required = false) String videoUrl,
            @RequestParam(required = false) String linkUrl,
            @RequestParam(defaultValue = "false") boolean special,
            @RequestParam(required = false) Integer specialDay,
            @RequestParam(value = "image", required = false) MultipartFile image
    ) {
        AdventActivity activity = adventService.findById(id);
        if (activity == null) {
            return "redirect:/admin?adventError=not-found";
        }

        AdventSeason adventSeason;
        try {
            adventSeason = AdventSeason.valueOf(season);
        } catch (Exception e) {
            return "redirect:/admin?adventError=bad-season";
        }

        activity.setSeason(adventSeason);
        activity.setTitle(title);
        activity.setDescription(blankToNull(description));
        activity.setInstructions(blankToNull(instructions));
        activity.setIcon(blankToNull(icon));
        activity.setImageUrl(blankToNull(imageUrl));
        activity.setVideoUrl(blankToNull(videoUrl));
        activity.setLinkUrl(blankToNull(linkUrl));
        activity.setSpecial(special);

        if (special) {
            if (specialDay == null || specialDay < 1 || specialDay > 31) {
                return "redirect:/admin?adventError=special-day-required";
            }

            int year = LocalDate.now().getYear();
            int daysInMonth = java.time.YearMonth
                    .of(year, adventSeason.getMonth())
                    .lengthOfMonth();

            if (specialDay > daysInMonth) {
                return "redirect:/admin?adventError=day-outside-month";
            }

            activity.setSpecialDay(specialDay);
        } else {
            activity.setSpecialDay(null);
        }

        adventService.save(activity, image);

        return "redirect:/admin?adventSuccess=edited";
    }

    @PostMapping("/advent/delete/{id}")
    public String deleteAdventActivity(@PathVariable Long id) {
        adventService.delete(id);
        return "redirect:/admin?adventSuccess=deleted";
    }

    // =========================================================
    //  ХЕЛПЕРЫ
    // =========================================================

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    private String normalizeChecklistInstructions(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }

        List<String> steps = raw.lines()
                .map(line -> line.replaceFirst("^[\\s•\\-–—*]+", ""))
                .map(line -> line.replaceFirst("^\\d+[.)]\\s*", ""))
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .toList();

        return steps.isEmpty() ? null : String.join("\n", steps);
    }

    // =========================================================
//  ПАЗЛЫ (задания для мини-игры PUZZLE)
// =========================================================

    @PostMapping("/mini-game/{id}/puzzles/add")
    public String addPuzzle(
            @PathVariable Long id,
            @RequestParam String title,
            @RequestParam int defaultSize,
            @RequestParam("image") MultipartFile image
    ) {
        MiniGame miniGame = miniGameService.findById(id);

        if (miniGame == null || !"PUZZLE".equalsIgnoreCase(miniGame.getGameType())) {
            return "redirect:/admin";
        }

        Puzzle puzzle = new Puzzle(title, null, defaultSize);
        puzzle.setMiniGame(miniGame);

        puzzleService.save(puzzle, image);

        return "redirect:/admin/mini-game/" + id + "/puzzles";
    }

    @PostMapping("/mini-game/puzzle/edit/{id}")
    public String editPuzzle(
            @PathVariable Long id,
            @RequestParam String title,
            @RequestParam int defaultSize,
            @RequestParam(value = "image", required = false) MultipartFile image,
            @RequestParam(defaultValue = "false") boolean active
    ) {
        Puzzle puzzle = puzzleService.findById(id);
        if (puzzle == null) return "redirect:/admin";

        puzzle.setTitle(title);
        puzzle.setDefaultSize(defaultSize);
        puzzle.setActive(active);

        puzzleService.save(puzzle, image);

        return "redirect:/admin/mini-game/"
                + puzzle.getMiniGame().getId()
                + "/puzzles";
    }

    @PostMapping("/mini-game/puzzle/delete/{id}")
    public String deletePuzzle(@PathVariable Long id) {
        Puzzle puzzle = puzzleService.findById(id);
        if (puzzle == null) return "redirect:/admin";

        Long miniGameId = puzzle.getMiniGame().getId();
        puzzleService.delete(id);

        return "redirect:/admin/mini-game/" + miniGameId + "/puzzles";
    }

    @GetMapping("/mini-game/{id}/puzzles")
    public String miniGamePuzzles(
            @PathVariable Long id,
            Model model
    ) {
        MiniGame miniGame = miniGameService.findById(id);

        if (miniGame == null
                || !"PUZZLE".equalsIgnoreCase(miniGame.getGameType())) {
            return "redirect:/admin";
        }

        model.addAttribute("miniGame", miniGame);
        model.addAttribute("puzzles", puzzleService.getByMiniGame(miniGame));

        return "admin-mini-game-puzzles";
    }

    @GetMapping("/spy/locations")
    public String spyLocationsAdmin(Model model) {
        model.addAttribute("locations", spyLocationRepository.findAll());
        return "admin-spy-locations";
    }

    @PostMapping("/spy/locations/add")
    public String addSpyLocation(
            @RequestParam String name,
            @RequestParam(required = false) String icon
    ) {
        SpyLocation loc = new SpyLocation();
        loc.setName(name);
        loc.setIcon(icon != null ? icon : "📍");
        spyLocationRepository.save(loc);
        return "redirect:/admin/spy/locations";
    }

    @PostMapping("/spy/locations/delete/{id}")
    public String deleteSpyLocation(@PathVariable Long id) {
        spyLocationRepository.deleteById(id);
        return "redirect:/admin/spy/locations";
    }

    // =========================================================
//  ВИКТОРИНА (QUIZ) — вопросы
// =========================================================

    @GetMapping("/mini-game/{id}/quiz")
    public String quizAdmin(
            @PathVariable Long id,
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String quizError,
            @RequestParam(required = false) String quizSuccess,
            Model model
    ) {
        MiniGame miniGame = miniGameService.findById(id);

        if (miniGame == null || !"QUIZ".equalsIgnoreCase(miniGame.getGameType())) {
            return "redirect:/admin";
        }

        QuizTopic selectedTopic = null;
        if (topic != null && !topic.isBlank()) {
            try {
                selectedTopic = QuizTopic.valueOf(topic);
            } catch (IllegalArgumentException ignored) {
            }
        }

        List<QuizQuestion> questions = quizQuestionService.findByMiniGame(miniGame, selectedTopic);

        Map<QuizTopic, Long> counts = new EnumMap<>(QuizTopic.class);
        for (QuizTopic t : QuizTopic.values()) {
            counts.put(t, quizQuestionService.countByTopic(miniGame, t));
        }

        model.addAttribute("miniGame", miniGame);
        model.addAttribute("questions", questions);
        model.addAttribute("topics", QuizTopic.values());
        model.addAttribute("topicCounts", counts);
        model.addAttribute("selectedTopic", selectedTopic);
        model.addAttribute("quizError", quizError);
        model.addAttribute("quizSuccess", quizSuccess);

        return "admin-mini-game-quiz";
    }

    @PostMapping("/mini-game/{id}/quiz/add")
    public String addQuizQuestion(
            @PathVariable Long id,
            @RequestParam QuizTopic topic,
            @RequestParam String questionText,
            @RequestParam String correctAnswer,
            @RequestParam(required = false) String wrong1,
            @RequestParam(required = false) String wrong2,
            @RequestParam(required = false) String wrong3,
            @RequestParam(required = false) String imageUrl,
            @RequestParam(required = false) String explanation,
            @RequestParam(value = "image", required = false) MultipartFile image
    ) {
        MiniGame miniGame = miniGameService.findById(id);
        if (miniGame == null) return "redirect:/admin";

        if (questionText == null || questionText.isBlank()
                || correctAnswer == null || correctAnswer.isBlank()) {
            return "redirect:/admin/mini-game/" + id + "/quiz?quizError=required";
        }

        if (quizQuestionService.isDuplicate(miniGame, questionText, null)) {
            return "redirect:/admin/mini-game/" + id + "/quiz?quizError=duplicate";
        }

        QuizQuestion q = new QuizQuestion(miniGame, topic,
                questionText.trim(), correctAnswer.trim());
        q.setWrong1(blankToNull(wrong1));
        q.setWrong2(blankToNull(wrong2));
        q.setWrong3(blankToNull(wrong3));
        q.setImageUrl(blankToNull(imageUrl));
        q.setExplanation(blankToNull(explanation));

        quizQuestionService.save(q, image);

        return "redirect:/admin/mini-game/" + id + "/quiz?quizSuccess=added";
    }

    @PostMapping("/mini-game/quiz/{questionId}/edit")
    public String editQuizQuestion(
            @PathVariable Long questionId,
            @RequestParam QuizTopic topic,
            @RequestParam String questionText,
            @RequestParam String correctAnswer,
            @RequestParam(required = false) String wrong1,
            @RequestParam(required = false) String wrong2,
            @RequestParam(required = false) String wrong3,
            @RequestParam(required = false) String imageUrl,
            @RequestParam(required = false) String explanation,
            @RequestParam(defaultValue = "false") boolean active,
            @RequestParam(value = "image", required = false) MultipartFile image
    ) {
        QuizQuestion q = quizQuestionService.findById(questionId);
        if (q == null) return "redirect:/admin";

        Long gameId = q.getMiniGame().getId();

        if (questionText == null || questionText.isBlank()
                || correctAnswer == null || correctAnswer.isBlank()) {
            return "redirect:/admin/mini-game/" + gameId + "/quiz?quizError=required";
        }

        if (quizQuestionService.isDuplicate(q.getMiniGame(), questionText, questionId)) {
            return "redirect:/admin/mini-game/" + gameId + "/quiz?quizError=duplicate";
        }

        q.setTopic(topic);
        q.setQuestionText(questionText.trim());
        q.setCorrectAnswer(correctAnswer.trim());
        q.setWrong1(blankToNull(wrong1));
        q.setWrong2(blankToNull(wrong2));
        q.setWrong3(blankToNull(wrong3));
        q.setImageUrl(blankToNull(imageUrl));
        q.setExplanation(blankToNull(explanation));
        q.setActive(active);

        quizQuestionService.save(q, image);

        return "redirect:/admin/mini-game/" + gameId + "/quiz?quizSuccess=edited";
    }

    @PostMapping("/mini-game/quiz/{questionId}/delete")
    public String deleteQuizQuestion(@PathVariable Long questionId) {
        QuizQuestion q = quizQuestionService.findById(questionId);
        if (q == null) return "redirect:/admin";

        Long gameId = q.getMiniGame().getId();
        quizQuestionService.delete(questionId);

        return "redirect:/admin/mini-game/" + gameId + "/quiz?quizSuccess=deleted";
    }

}