package com.example.dailyactivity;

import com.example.dailyactivity.model.Activity;
import com.example.dailyactivity.repository.ActivityRepository;
import com.example.dailyactivity.service.ActivityService;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

@Controller
@RequestMapping("/admin/activities")
public class ActivityImportController {

    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024;

    private static final Set<String> ALLOWED_CATEGORIES = Set.of(
            "active",
            "creative",
            "learning",
            "entertainment",
            "couple"
    );

    private static final Set<String> ALLOWED_LOCATIONS = Set.of(
            "home",
            "outside",
            "friends",
            "anywhere"
    );

    private final ActivityService activityService;
    private final ActivityRepository activityRepository;

    public ActivityImportController(
            ActivityService activityService,
            ActivityRepository activityRepository
    ) {
        this.activityService = activityService;
        this.activityRepository = activityRepository;
    }

    /**
     * Скачать шаблон CSV.
     */
    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate() {

        String csv = "\uFEFF"
                + "title;description;category;duration;location;instructions;benefit;interestingFact;imageUrl;linkUrl;videoUrl\r\n"
                + "\"Прогулка с наблюдением за природой\";\"Выйди на прогулку и обрати внимание на окружающий мир.\";active;30;outside;\"1. Выбери маршрут. 2. Найди пять интересных деталей.\";\"Помогает переключиться и отдохнуть.\";\"Наблюдение за природой развивает внимательность.\";;;\r\n";

        byte[] content = csv.getBytes(StandardCharsets.UTF_8);

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"activities-template.csv\""
                )
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(content);
    }

    /**
     * Импорт занятий.
     * Важно: только добавление. Существующие записи не удаляются и не обновляются.
     */
    @PostMapping("/import")
    public String importCsv(
            @RequestParam("file") MultipartFile file,
            RedirectAttributes redirectAttributes
    ) {

        if (file == null || file.isEmpty()) {
            redirectAttributes.addAttribute("activityImportError", "file-empty");
            return "redirect:/admin";
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            redirectAttributes.addAttribute("activityImportError", "file-too-big");
            return "redirect:/admin";
        }

        int added = 0;
        List<String> errors = new ArrayList<>();

        try (
                Reader reader = new InputStreamReader(
                        file.getInputStream(),
                        StandardCharsets.UTF_8
                );
                CSVParser parser = CSVParser.parse(
                        reader,
                        CSVFormat.DEFAULT.builder()
                                .setDelimiter(';')
                                .setTrim(true)
                                .setIgnoreEmptyLines(true)
                                .build()
                )
        ) {

            List<CSVRecord> records = parser.getRecords();

            if (records.isEmpty()) {
                redirectAttributes.addAttribute(
                        "activityImportError",
                        "file-empty"
                );
                return "redirect:/admin";
            }

            // Читаем заголовки и убираем BOM, если он присутствует.
            Map<String, Integer> headers = new HashMap<>();
            CSVRecord headerRecord = records.get(0);

            for (int i = 0; i < headerRecord.size(); i++) {
                String header = headerRecord.get(i)
                        .replace("\uFEFF", "")
                        .trim()
                        .toLowerCase(Locale.ROOT);

                headers.put(header, i);
            }

            List<String> requiredHeaders = List.of(
                    "title",
                    "description",
                    "category",
                    "duration",
                    "location"
            );

            List<String> missingHeaders = requiredHeaders.stream()
                    .filter(header -> !headers.containsKey(header))
                    .toList();

            if (!missingHeaders.isEmpty()) {
                redirectAttributes.addAttribute(
                        "activityImportError",
                        "invalid-headers"
                );
                redirectAttributes.addFlashAttribute(
                        "activityImportErrors",
                        List.of(
                                "В CSV отсутствуют обязательные столбцы: "
                                        + String.join(", ", missingHeaders)
                        )
                );
                return "redirect:/admin";
            }

            // Загружаем названия уже существующих занятий.
            // Это нужно только для проверки дубликатов, не для изменения записей.
            Set<String> knownTitles = new HashSet<>();

            activityRepository.findAll().forEach(activity -> {
                if (activity.getTitle() != null) {
                    knownTitles.add(normalizeTitle(activity.getTitle()));
                }
            });

            // Первая запись — заголовок, поэтому начинаем со второй.
            for (int i = 1; i < records.size(); i++) {

                CSVRecord record = records.get(i);
                long rowNumber = i + 1L;

                try {
                    String title = getValue(record, headers, "title");
                    String description = getValue(record, headers, "description");
                    String category = getValue(record, headers, "category");
                    String durationText = getValue(record, headers, "duration");
                    String location = getValue(record, headers, "location");

                    if (isBlank(title)) {
                        errors.add("Строка " + rowNumber + ": не указано название.");
                        continue;
                    }

                    if (isBlank(description)) {
                        errors.add("Строка " + rowNumber + ": не указано описание.");
                        continue;
                    }

                    if (isBlank(category) || !ALLOWED_CATEGORIES.contains(category)) {
                        errors.add(
                                "Строка " + rowNumber
                                        + ": неизвестная категория '" + category
                                        + "'. Допустимые значения: "
                                        + String.join(", ", ALLOWED_CATEGORIES) + "."
                        );
                        continue;
                    }

                    if (isBlank(location) || !ALLOWED_LOCATIONS.contains(location)) {
                        errors.add(
                                "Строка " + rowNumber
                                        + ": неизвестное место '" + location
                                        + "'. Допустимые значения: "
                                        + String.join(", ", ALLOWED_LOCATIONS) + "."
                        );
                        continue;
                    }

                    int duration;

                    try {
                        duration = Integer.parseInt(durationText);
                    } catch (NumberFormatException exception) {
                        errors.add(
                                "Строка " + rowNumber
                                        + ": длительность должна быть целым числом."
                        );
                        continue;
                    }

                    if (duration < 1) {
                        errors.add(
                                "Строка " + rowNumber
                                        + ": длительность должна быть больше нуля."
                        );
                        continue;
                    }

                    if (title.length() > 255
                            || description.length() > 2000
                            || getValue(record, headers, "instructions").length() > 5000
                            || getValue(record, headers, "benefit").length() > 2000
                            || getValue(record, headers, "interestingFact").length() > 2000
                            || getValue(record, headers, "imageUrl").length() > 2000
                            || getValue(record, headers, "linkUrl").length() > 2000
                            || getValue(record, headers, "videoUrl").length() > 2000) {

                        errors.add(
                                "Строка " + rowNumber
                                        + ": одно или несколько полей превышают допустимую длину."
                        );
                        continue;
                    }

                    String normalizedTitle = normalizeTitle(title);

                    if (knownTitles.contains(normalizedTitle)) {
                        errors.add(
                                "Строка " + rowNumber
                                        + ": занятие с таким названием уже существует — '"
                                        + title + "'."
                        );
                        continue;
                    }

                    Activity activity = new Activity();

                    activity.setTitle(title);
                    activity.setDescription(description);
                    activity.setCategory(category);
                    activity.setDuration(duration);
                    activity.setLocation(location);

                    activity.setInstructions(
                            blankToNull(getValue(record, headers, "instructions"))
                    );
                    activity.setBenefit(
                            blankToNull(getValue(record, headers, "benefit"))
                    );
                    activity.setInterestingFact(
                            blankToNull(getValue(record, headers, "interestingFact"))
                    );
                    activity.setImageUrl(
                            blankToNull(getValue(record, headers, "imageUrl"))
                    );
                    activity.setLinkUrl(
                            blankToNull(getValue(record, headers, "linkUrl"))
                    );
                    activity.setVideoUrl(
                            blankToNull(getValue(record, headers, "videoUrl"))
                    );

                    activityService.save(activity, null);

                    knownTitles.add(normalizedTitle);
                    added++;

                } catch (Exception exception) {
                    errors.add(
                            "Строка " + rowNumber
                                    + ": не удалось добавить занятие. "
                                    + safeErrorMessage(exception)
                    );
                }
            }

        } catch (Exception exception) {
            redirectAttributes.addAttribute(
                    "activityImportError",
                    "parse-error"
            );
            redirectAttributes.addFlashAttribute(
                    "activityImportErrors",
                    List.of(
                            "Не удалось прочитать CSV-файл: "
                                    + safeErrorMessage(exception)
                    )
            );
            return "redirect:/admin";
        }

        redirectAttributes.addAttribute("activityImportAdded", added);
        redirectAttributes.addAttribute("activityImportSkipped", errors.size());

        if (!errors.isEmpty()) {
            redirectAttributes.addFlashAttribute(
                    "activityImportErrors",
                    errors
            );
        }

        return "redirect:/admin";
    }

    private String getValue(
            CSVRecord record,
            Map<String, Integer> headers,
            String column
    ) {
        Integer index = headers.get(column);

        if (index == null || index >= record.size()) {
            return "";
        }

        return record.get(index).trim();
    }

    private String normalizeTitle(String title) {
        return Normalizer.normalize(title, Normalizer.Form.NFKC)
                .trim()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private String safeErrorMessage(Exception exception) {
        String message = exception.getMessage();

        if (message == null || message.isBlank()) {
            return exception.getClass().getSimpleName();
        }

        return message.length() > 200
                ? message.substring(0, 200)
                : message;
    }
}