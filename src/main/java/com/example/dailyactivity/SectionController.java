package com.example.dailyactivity;

import com.example.dailyactivity.model.*;
import com.example.dailyactivity.repository.ActivityCompletionRepository;
import com.example.dailyactivity.repository.PersonalActivityRepository;
import com.example.dailyactivity.repository.UserRepository;
import com.example.dailyactivity.service.AchievementService;
import com.example.dailyactivity.service.ChallengeService;
import com.example.dailyactivity.service.FriendService;
import com.example.dailyactivity.service.MiniGameService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;


import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Controller
public class SectionController {

    private final UserRepository userRepository;
    private final ChallengeService challengeService;
    private final ActivityCompletionRepository activityCompletionRepository;
    private final PersonalActivityRepository personalActivityRepository;
    private final AchievementService achievementService;
    private final MiniGameService miniGameService;
    private final FriendService friendService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public SectionController(
            UserRepository userRepository,
            ChallengeService challengeService,
            ActivityCompletionRepository activityCompletionRepository,
            PersonalActivityRepository personalActivityRepository,
            AchievementService achievementService,
            MiniGameService miniGameService,
            FriendService friendService) {

        this.userRepository = userRepository;
        this.challengeService = challengeService;
        this.activityCompletionRepository = activityCompletionRepository;
        this.personalActivityRepository = personalActivityRepository;
        this.achievementService = achievementService;
        this.miniGameService = miniGameService;
        this.friendService = friendService;
    }

    @GetMapping("/section")
    public String section(
            Authentication authentication,
            Model model) {

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        DailyChallenge challenge = challengeService.getTodayChallenge(user);
        long completedCount = challengeService.getCompletedCount(user);

        List<UserAchievement> userAchievements =
                achievementService.getUserAchievements(user);

        List<AchievementView> achievementViews = new ArrayList<>();

        for (UserAchievement userAchievement : userAchievements) {
            for (AchievementType type : AchievementType.values()) {
                if (type.getKey().equals(userAchievement.getAchievementKey())) {
                    achievementViews.add(new AchievementView(type, true));
                    break;
                }
            }
        }

        model.addAttribute("userAchievements", achievementViews);
        model.addAttribute("earnedAchievementsCount", achievementViews.size());
        model.addAttribute("totalAchievementsCount", AchievementType.values().length);

        model.addAttribute("user", user);
        model.addAttribute(
                "showEmailPrompt",
                (user.getEmail() == null || !user.isEmailVerified())
                        && (user.getEmailReminderAfter() == null
                        || !user.getEmailReminderAfter().isAfter(LocalDateTime.now()))
        );
        model.addAttribute("challenge", challenge);
        model.addAttribute("completedCount", completedCount);

        String inviteCode = friendService.getOrCreateInviteCode(user.getUsername());
        String friendInviteUrl = "/invite/" + inviteCode;

        List<FriendView> friends = friendService.getFriends(user.getUsername()).stream()
                .map(f -> new FriendView(
                        f.getId(),
                        (f.getDisplayName() != null && !f.getDisplayName().isBlank())
                                ? f.getDisplayName()
                                : f.getUsername(),
                        "В друзьях"
                ))
                .toList();

        List<FriendRequestView> friendRequests = friendService.getIncomingRequests(user.getUsername()).stream()
                .map(req -> {
                    User requester = req.getRequester();
                    String fromName = (requester.getDisplayName() != null && !requester.getDisplayName().isBlank())
                            ? requester.getDisplayName()
                            : requester.getUsername();
                    return new FriendRequestView(req.getId(), fromName);
                })
                .toList();

        List<ChallengeInviteView> challengeInvites = friendService.getUnreadChallengeInvites(user.getUsername());

        List<FriendService.GameChallengeInviteView> gameChallengeInvites =
                friendService.getUnreadGameChallengeInvites(user.getUsername());

        model.addAttribute("friendInviteUrl", friendInviteUrl);
        model.addAttribute("friends", friends);
        model.addAttribute("friendsCount", friends.size());
        model.addAttribute("friendRequests", friendRequests);
        model.addAttribute("challengeInvites", challengeInvites);
        model.addAttribute("gameChallengeInvites", gameChallengeInvites);
        model.addAttribute(
                "unreadNotificationsCount",
                friendRequests.size() + challengeInvites.size() + gameChallengeInvites.size()
        );
        return "section";
    }

    @PostMapping("/my-activity/personal/add")
    public String addPersonalActivity(
            Authentication authentication,
            @RequestParam String title,
            @RequestParam(required = false) String description,
            @RequestParam(required = false) String link,
            @RequestParam String date) {

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        LocalDate activityDate = LocalDate.parse(date);

        title = title.trim();

        if (!title.isEmpty()) {
            PersonalActivity personalActivity = new PersonalActivity(
                    user,
                    title,
                    description != null ? description.trim() : null,
                    link != null ? link.trim() : null,
                    activityDate
            );

            personalActivityRepository.save(personalActivity);
        }

        return "redirect:/my-activity?year="
                + activityDate.getYear()
                + "&month="
                + activityDate.getMonthValue()
                + "&date="
                + activityDate;
    }

    @PostMapping("/my-activity/personal/delete/{id}")
    public String deletePersonalActivity(
            Authentication authentication,
            @PathVariable Long id) {

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        PersonalActivity personalActivity =
                personalActivityRepository.findById(id)
                        .orElseThrow(() ->
                                new IllegalStateException("Занятие не найдено"));

        // Удалять можно только своё занятие
        if (!personalActivity.getUser().getId().equals(user.getId())) {
            throw new IllegalStateException("Нет доступа к этому занятию");
        }

        LocalDate activityDate = personalActivity.getActivityDate();

        personalActivityRepository.delete(personalActivity);

        return "redirect:/my-activity?year="
                + activityDate.getYear()
                + "&month="
                + activityDate.getMonthValue()
                + "&date="
                + activityDate;
    }

    @GetMapping("/mini-games")
    public String miniGames(Model model, Authentication authentication) {
        List<MiniGame> miniGames =
                miniGameService.findActiveStandaloneGames();

        List<MiniGame> wordGames =
                miniGameService.findActiveGamesByType("WORD");
        List<MiniGame> memoryGames =
                miniGameService.findActiveGamesByType("MEMORY");

        String wordGameIds = wordGames.stream()
                .map(g -> String.valueOf(g.getId()))
                .collect(java.util.stream.Collectors.joining(","));

        String memoryGameIds = memoryGames.stream()
                .map(g -> String.valueOf(g.getId()))
                .collect(java.util.stream.Collectors.joining(","));

        List<Map<String, Object>> friendDtos = List.of();

        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            try {
                friendDtos = friendService.getFriends(authentication.getName()).stream()
                        .map(u -> {
                            Map<String, Object> m = new java.util.LinkedHashMap<>();
                            m.put("id", u.getId());
                            m.put("username", u.getUsername());
                            String display = (u.getDisplayName() != null && !u.getDisplayName().isBlank())
                                    ? u.getDisplayName()
                                    : u.getUsername();
                            m.put("displayName", display != null ? display : "");
                            return m;
                        })
                        .toList();
            } catch (Exception e) {
                friendDtos = List.of();
            }
        }

        String friendsJson = "[]";
        try {
            friendsJson = objectMapper.writeValueAsString(friendDtos).replace("<", "\\u003c");
        } catch (Exception ignored) {
            friendsJson = "[]";
        }

        model.addAttribute("miniGames", miniGames);
        model.addAttribute("wordGameIds", wordGameIds);
        model.addAttribute("memoryGameIds", memoryGameIds);
        model.addAttribute("friendsJson", friendsJson);
        return "mini-games";
    }

    @GetMapping("/my-activity")
    public String myActivity(
            Authentication authentication,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) String date,
            Model model) {

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return "redirect:/login";
        }

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        // Если месяц не передан, показываем текущий.
        YearMonth currentMonth = YearMonth.now();

        int selectedYear = year != null ? year : currentMonth.getYear();
        int selectedMonth = month != null ? month : currentMonth.getMonthValue();

        // Защита от некорректных значений в URL.
        if (selectedMonth < 1 || selectedMonth > 12) {
            selectedYear = currentMonth.getYear();
            selectedMonth = currentMonth.getMonthValue();
        }

        YearMonth displayedMonth = YearMonth.of(selectedYear, selectedMonth);

        LocalDate firstDay = displayedMonth.atDay(1);
        LocalDate nextMonth = displayedMonth.plusMonths(1).atDay(1);

        LocalDateTime start = firstDay.atStartOfDay();
        LocalDateTime end = nextMonth.atStartOfDay();

        List<ActivityCompletion> monthCompletions =
                activityCompletionRepository
                        .findByUserAndCompletedAtGreaterThanEqualAndCompletedAtLessThanOrderByCompletedAtAsc(
                                user, start, end);

        List<PersonalActivity> personalActivities =
                personalActivityRepository
                        .findByUserAndActivityDateBetweenOrderByActivityDateAscCreatedAtAsc(
                                user,
                                firstDay,
                                displayedMonth.atEndOfMonth()
                        );

        LocalDate selectedDate = null;

        if (date != null && !date.isBlank()) {
            try {
                LocalDate parsedDate = LocalDate.parse(date);

                if (YearMonth.from(parsedDate).equals(displayedMonth)) {
                    selectedDate = parsedDate;
                }
            } catch (java.time.format.DateTimeParseException ignored) {
                // Некорректная дата не выбирается.
            }
        }

        // Если дата не выбрана, список событий пока пуст.
        List<ActivityCompletion> selectedDayCompletions = new ArrayList<>();

        if (selectedDate != null) {
            for (ActivityCompletion completion : monthCompletions) {
                if (completion.getCompletedAt() != null
                        && completion.getCompletedAt().toLocalDate()
                        .equals(selectedDate)) {
                    selectedDayCompletions.add(completion);
                }
            }
        }

        List<PersonalActivity> selectedDayPersonalActivities =
                new ArrayList<>();

        if (selectedDate != null) {
            for (PersonalActivity personalActivity : personalActivities) {
                if (personalActivity.getActivityDate().equals(selectedDate)) {
                    selectedDayPersonalActivities.add(personalActivity);
                }
            }
        }

        // Список ячеек календаря: сначала пустые ячейки до первого числа,
        // затем все дни месяца.
        List<CalendarDay> calendarDays = new ArrayList<>();

        int firstDayOffset =
                firstDay.getDayOfWeek().getValue() - DayOfWeek.MONDAY.getValue();

        for (int i = 0; i < firstDayOffset; i++) {
            calendarDays.add(CalendarDay.empty());
        }

        for (int day = 1; day <= displayedMonth.lengthOfMonth(); day++) {
            LocalDate currentDate = displayedMonth.atDay(day);

            long count = monthCompletions.stream()
                    .filter(completion -> completion.getCompletedAt() != null)
                    .filter(completion ->
                            completion.getCompletedAt().toLocalDate()
                                    .equals(currentDate))
                    .count();

            boolean hasPersonalActivities = personalActivities.stream()
                    .anyMatch(personalActivity ->
                            personalActivity.getActivityDate().equals(currentDate));

            calendarDays.add(new CalendarDay(
                    currentDate,
                    day,
                    count,
                    hasPersonalActivities,
                    currentDate.equals(LocalDate.now()),
                    currentDate.equals(selectedDate)
            ));
        }

        String[] monthNames = {
                "Январь",
                "Февраль",
                "Март",
                "Апрель",
                "Май",
                "Июнь",
                "Июль",
                "Август",
                "Сентябрь",
                "Октябрь",
                "Ноябрь",
                "Декабрь"
        };

        String monthName = monthNames[displayedMonth.getMonthValue() - 1];

        model.addAttribute("user", user);
        model.addAttribute("calendarDays", calendarDays);
        model.addAttribute("monthName", monthName);
        model.addAttribute("year", displayedMonth.getYear());
        model.addAttribute("month", displayedMonth.getMonthValue());
        model.addAttribute("previousMonth", displayedMonth.minusMonths(1));
        model.addAttribute("nextMonth", displayedMonth.plusMonths(1));
        model.addAttribute("selectedDate", selectedDate);
        model.addAttribute("selectedDayCompletions", selectedDayCompletions);
        model.addAttribute("personalActivities", personalActivities);
        model.addAttribute(
                "selectedDayPersonalActivities",
                selectedDayPersonalActivities
        );

        return "activity-calendar";
    }


    @PostMapping("/section/challenge/start")
    public String startChallenge(Authentication authentication) {

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        DailyChallenge challenge = challengeService.getTodayChallenge(user);

        if (challenge != null) {
            challengeService.startChallenge(challenge);
        }

        return "redirect:/section";
    }

    @PostMapping("/section/challenge/decline")
    public String declineChallenge(Authentication authentication) {

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        DailyChallenge challenge = challengeService.getTodayChallenge(user);

        if (challenge != null) {
            challengeService.declineChallenge(challenge);
        }

        return "redirect:/section";
    }

    @PostMapping("/section/challenge/complete")
    public String completeChallenge(Authentication authentication) {

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        DailyChallenge challenge = challengeService.getTodayChallenge(user);

        if (challenge != null) {
            challengeService.completeChallenge(challenge);
        }

        return "redirect:/section";
    }

    @PostMapping("/section/name")
    public String updateName(
            Authentication authentication,
            @RequestParam String displayName) {

        User user = userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new IllegalStateException("Пользователь не найден"));

        displayName = displayName.trim();

        if (!displayName.isEmpty()) {
            user.setDisplayName(displayName);
            userRepository.save(user);
        }

        return "redirect:/section";
    }

    public static class CalendarDay {

        private final LocalDate date;
        private final int dayNumber;
        private final long completionCount;
        private final boolean hasPersonalActivities;
        private final boolean today;
        private final boolean selected;

        private CalendarDay(
                LocalDate date,
                int dayNumber,
                long completionCount,
                boolean hasPersonalActivities,
                boolean today,
                boolean selected) {
            this.date = date;
            this.dayNumber = dayNumber;
            this.completionCount = completionCount;
            this.hasPersonalActivities = hasPersonalActivities;
            this.today = today;
            this.selected = selected;
        }

        public static CalendarDay empty() {
            return new CalendarDay(null, 0, 0, false, false, false);
        }

        public LocalDate getDate() {
            return date;
        }

        public int getDayNumber() {
            return dayNumber;
        }

        public long getCompletionCount() {
            return completionCount;
        }

        public boolean isEmpty() {
            return date == null;
        }

        public boolean isToday() {
            return today;
        }

        public boolean isSelected() {
            return selected;
        }

        public boolean hasCompletions() {return completionCount > 0;        }

        public boolean hasPersonalActivities() {
            return hasPersonalActivities;
        }
    }
}