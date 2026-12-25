package com.example.dailyactivity;

import com.example.dailyactivity.model.ActivityCompletion;
import com.example.dailyactivity.model.FriendView;
import com.example.dailyactivity.model.User;
import com.example.dailyactivity.repository.*;
import com.example.dailyactivity.service.*;
import org.springframework.security.core.Authentication;

import com.example.dailyactivity.model.Activity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.security.Principal;

@Controller
public class HomeController {

    private final ActivityService activityService;
    private final RecommendationService recommendationService;
    private final UserRepository userRepository;
    private final LikeRepository likeRepository;
    private final FavoriteRepository favoriteRepository;
    private final DailyRecommendationRepository dailyRecommendationRepository;
    private final ActivityCompletionRepository activityCompletionRepository;
    private final ActivityRepository activityRepository;
    private final AchievementService achievementService;
    private final AchievementCheckerService achievementCheckerService;
    private final FriendService friendService;


    public HomeController(
            ActivityService activityService,
            RecommendationService recommendationService,
            UserRepository userRepository,
            LikeRepository likeRepository,
            FavoriteRepository favoriteRepository,
            DailyRecommendationRepository dailyRecommendationRepository,
            ActivityCompletionRepository activityCompletionRepository,
            ActivityRepository activityRepository,
            AchievementService achievementService,
            AchievementCheckerService achievementCheckerService,
            FriendService friendService) {

        this.activityService = activityService;
        this.recommendationService = recommendationService;
        this.userRepository = userRepository;
        this.likeRepository = likeRepository;
        this.favoriteRepository = favoriteRepository;
        this.dailyRecommendationRepository = dailyRecommendationRepository;
        this.activityCompletionRepository = activityCompletionRepository;
        this.activityRepository = activityRepository;
        this.achievementService = achievementService;
        this.achievementCheckerService = achievementCheckerService;
        this.friendService = friendService;
    }

    @GetMapping("/")
    public String home(HttpSession session) {

        // Возвращение на главную означает новый выбор.
        // Старый список "Другое занятие" больше не должен влиять
        // на следующий вход в категорию.
        session.removeAttribute("activityHistory");

        return "index";
    }

    @GetMapping("/surprise")
    public String surprise(
            @RequestParam(required = false) Long activityId,
            Model model,
            HttpSession session,
            Authentication authentication) {

        Map<String, Set<Long>> history =
                (Map<String, Set<Long>>) session.getAttribute(
                        "activityHistory"
                );

        if (history == null) {
            history = new HashMap<>();
            session.setAttribute("activityHistory", history);
        }

        Set<Long> usedIds = history.computeIfAbsent(
                "surprise",
                key -> new HashSet<>()
        );

        Activity activity;
        boolean personalRecommendation = false;

        if (activityId != null) {

            activity = activityService
                    .getActivityById(activityId)
                    .orElse(null);

        } else {

            activity = null;

            boolean loggedIn =
                    authentication != null
                            && authentication.isAuthenticated()
                            && !"anonymousUser".equals(
                            authentication.getPrincipal()
                    );

            if (loggedIn) {

                User user = userRepository
                        .findByUsername(authentication.getName())
                        .orElse(null);

                if (user != null) {

                    LocalDate today = LocalDate.now();

                    DailyRecommendation dailyRecommendation =
                            dailyRecommendationRepository
                                    .findByUserAndRecommendationDate(
                                            user,
                                            today
                                    )
                                    .orElse(null);

                    if (dailyRecommendation != null) {

                    } else {

                        Activity recommended =
                                recommendationService
                                        .getPersonalRecommendation(user);

                        if (recommended != null) {

                            dailyRecommendation =
                                    new DailyRecommendation(
                                            user,
                                            recommended,
                                            today
                                    );

                            dailyRecommendationRepository.save(
                                    dailyRecommendation
                            );

                            activity = recommended;
                            personalRecommendation = true;

                            usedIds.add(recommended.getId());
                        }
                    }
                }
            }

            if (activity == null) {

                activity =
                        activityService.getRandomSurpriseActivity(usedIds);

                if (activity != null) {
                    usedIds.add(activity.getId());
                }
            }
        }

        model.addAttribute(
                "personalRecommendation",
                personalRecommendation
        );

        model.addAttribute("activity", activity);

        model.addAttribute(
                "selectedCategory",
                activity != null ? activity.getCategory() : null
        );

        model.addAttribute(
                "selectedDuration",
                activity != null ? activity.getDuration() : null
        );

        model.addAttribute(
                "selectedLocation",
                activity != null ? activity.getLocation() : null
        );

        model.addAttribute("surprise", true);

        boolean loggedIn =
                authentication != null
                        && authentication.isAuthenticated()
                        && !"anonymousUser".equals(
                        authentication.getPrincipal()
                );

        model.addAttribute("loggedIn", loggedIn);

        if (loggedIn && activity != null) {

            User user = userRepository
                    .findByUsername(authentication.getName())
                    .orElse(null);

            if (user != null) {

                model.addAttribute(
                        "liked",
                        likeRepository
                                .findByUserAndActivity(user, activity)
                                .isPresent()
                );

                model.addAttribute(
                        "favorite",
                        favoriteRepository
                                .findByUserAndActivity(user, activity)
                                .isPresent()
                );

                model.addAttribute(
                        "completed",
                        activityCompletionRepository
                                .existsByUserAndActivityId(
                                        user,
                                        activity.getId()
                                )
                );

            } else {
                model.addAttribute("liked", false);
                model.addAttribute("favorite", false);
                model.addAttribute("completed", false);
            }

        } else {
            model.addAttribute("liked", false);
            model.addAttribute("favorite", false);
            model.addAttribute("completed", false);
        }

        List<Activity> activitiesList = activityRepository.findAll().stream()
                .filter(a -> {
                    String cat = a.getCategory();
                    // Исключаем "Для двоих"
                    return cat == null || !"couple".equalsIgnoreCase(cat.trim());
                })
                .toList();

        if (activity != null) {
            List<Activity> sortedList = new ArrayList<>();
            sortedList.add(activity); // Рекомендация сверху

            // Добавляем остальные, исключая дубликат
            for (Activity a : activitiesList) {
                if (!a.getId().equals(activity.getId())) {
                    sortedList.add(a);
                }
            }
            activitiesList = sortedList;
        }

        model.addAttribute("activitiesList", activitiesList);

        User currentUser = null;
        if (loggedIn) {
            currentUser = userRepository.findByUsername(authentication.getName()).orElse(null);
        }

        List<FriendView> friends = List.of();
        if (loggedIn && currentUser != null) {
            friends = friendService.getFriends(currentUser.getUsername()).stream()
                    .map(f -> new FriendView(
                            f.getId(),
                            (f.getDisplayName() != null && !f.getDisplayName().isBlank())
                                    ? f.getDisplayName()
                                    : f.getUsername(),
                            "В друзьях"
                    ))
                    .toList();
        }
        model.addAttribute("friends", friends);

        return "activity";
    }

    @GetMapping("/activity")
    public String getActivity(
            @RequestParam String category,
            @RequestParam(required = false) Integer duration,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) Long activityId,
            Model model,
            HttpSession session,
            Authentication authentication,
            Principal principal) {

        // 1. Определяем пользователя
        boolean loggedIn = authentication != null
                && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getPrincipal());

        User currentUser = null;
        if (loggedIn) {
            currentUser = userRepository.findByUsername(authentication.getName()).orElse(null);
        }

        // 2. Собираем ID пройденных мини-игр (для фильтрации)
        Set<Long> completedMiniGameActivityIds = new HashSet<>();
        if (currentUser != null) {
            List<ActivityCompletion> completions = activityCompletionRepository.findByUserAndSource(currentUser, "CARD");
            for (ActivityCompletion completion : completions) {
                Long completedActivityId = completion.getActivityId();
                if (completedActivityId != null) {
                    Activity completedActivity = activityService.getActivityById(completedActivityId).orElse(null);
                    if (completedActivity != null && completedActivity.getMiniGame() != null) {
                        String gameType = completedActivity.getMiniGame().getGameType();
                        // Скрываем только те, которые нельзя проходить повторно
                        if (!"MEMORY".equalsIgnoreCase(gameType) && !"CROCODILE".equalsIgnoreCase(gameType)) {
                            completedMiniGameActivityIds.add(completedActivityId);
                        }
                    }
                }
            }
        }

        // 3. Получаем СПИСОК занятий (с учетом фильтрации)
        List<Activity> activitiesList = activityService.getFilteredActivities(
                category, duration, location, completedMiniGameActivityIds
        );
        model.addAttribute("activitiesList", activitiesList);

        // 4. Находим текущее занятие для отображения
        Activity activity;
        if (activityId != null) {
            activity = activityService.getActivityById(activityId).orElse(null);
        } else if (!activitiesList.isEmpty()) {
            activity = activitiesList.get(0);
        } else {
            activity = null;
        }

        List<FriendView> friends = List.of();
        if (loggedIn && currentUser != null) {
            friends = friendService.getFriends(currentUser.getUsername()).stream()
                    .map(f -> new FriendView(
                            f.getId(),
                            (f.getDisplayName() != null && !f.getDisplayName().isBlank())
                                    ? f.getDisplayName()
                                    : f.getUsername(),
                            "В друзьях"
                    ))
                    .toList();
        }
        model.addAttribute("friends", friends);

        // 5. Передаем данные в модель
        model.addAttribute("activity", activity);
        model.addAttribute("selectedCategory", category);
        model.addAttribute("selectedDuration", duration);
        model.addAttribute("selectedLocation", location);
        model.addAttribute("surprise", false);
        model.addAttribute("randomActivity", activityId == null);
        model.addAttribute("loggedIn", loggedIn);

        // 6. Проверяем лайки/избранное
        if (loggedIn && activity != null && currentUser != null) {
            model.addAttribute("liked", likeRepository.findByUserAndActivity(currentUser, activity).isPresent());
            model.addAttribute("favorite", favoriteRepository.findByUserAndActivity(currentUser, activity).isPresent());
            model.addAttribute("completed", activityCompletionRepository.existsByUserAndActivityId(currentUser, activity.getId()));
        } else {
            model.addAttribute("liked", false);
            model.addAttribute("favorite", false);
            model.addAttribute("completed", false);
        }

        return "activity";
    }

    @GetMapping("/privacy")
    public String privacy() {
        return "privacy";
    }

    @GetMapping("/api/activities/swipe")
    @ResponseBody
    public List<Activity> getActivitiesForSwipe(
            @RequestParam String category,
            @RequestParam(required = false) Integer duration,
            @RequestParam(required = false) String location,
            HttpSession session) {

        // Получаем все занятия нужной категории из репозитория
        List<Activity> activities = activityRepository.findByCategory(category);

        // Применяем фильтры (время и место)
        List<Activity> filtered = activities.stream()
                .filter(a -> duration == null || a.getDuration() <= duration)
                .filter(a -> location == null || "anywhere".equals(location) || location.equals(a.getLocation()))
                .toList();

        // (Опционально) Можно перемешать список, чтобы каждый раз был разный порядок
        List<Activity> shuffled = new ArrayList<>(filtered);
        Collections.shuffle(shuffled);

        return shuffled;
    }

    @PostMapping("/activity/{id}/toggle-complete")
    @ResponseBody
    public String toggleComplete(
            @PathVariable Long id,
            Authentication authentication) {

        // 1. Проверка авторизации
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            return "AUTH_REQUIRED";
        }

        User user = userRepository.findByUsername(authentication.getName()).orElse(null);
        if (user == null) return "AUTH_REQUIRED";

        Activity activity = activityService.getActivityById(id).orElse(null);
        if (activity == null) return "ERROR";

        // 2. Проверяем, есть ли уже отметка о выполнении для этой карточки
        // (используем ваш репозиторий, метод может называться чуть иначе)
        var existingCompletion = activityCompletionRepository
                .findFirstByUserAndActivityIdAndSourceOrderByCompletedAtDesc(user, id, "CARD");

        if (existingCompletion.isPresent()) {
            // Если есть — удаляем (снимаем галочку)
            activityCompletionRepository.delete(existingCompletion.get());
            return "UNCOMPLETED";
        } else {
            // Если нет — создаем новую (ставим галочку)
            ActivityCompletion completion = new ActivityCompletion(
                    user,
                    activity,
                    LocalDateTime.now(),
                    "CARD",
                    null
            );
            activityCompletionRepository.save(completion);

            achievementCheckerService.checkCompletionAchievements(user);

            return "COMPLETED";
        }
    }
}

