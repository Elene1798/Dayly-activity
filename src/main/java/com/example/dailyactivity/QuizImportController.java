package com.example.dailyactivity;

import com.example.dailyactivity.model.MiniGame;
import com.example.dailyactivity.model.QuizQuestion;
import com.example.dailyactivity.model.QuizTopic;
import com.example.dailyactivity.service.MiniGameService;
import com.example.dailyactivity.service.QuizQuestionService;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Controller
@RequestMapping("/admin/mini-game/{id}/quiz")
public class QuizImportController {

    private final MiniGameService miniGameService;
    private final QuizQuestionService quizQuestionService;

    public QuizImportController(MiniGameService miniGameService,
                                QuizQuestionService quizQuestionService) {
        this.miniGameService = miniGameService;
        this.quizQuestionService = quizQuestionService;
    }

    /** Скачать шаблон CSV. */
    @GetMapping("/template")
    public ResponseEntity<byte[]> downloadTemplate(@PathVariable Long id) throws IOException {

        String csv = "\uFEFF" // BOM для Excel + UTF-8
                + "topic;question;correct;wrong1;wrong2;wrong3;imageUrl;explanation\r\n"
                + "FLAGS;Флаг какой страны — белое полотно с красным кругом?;Япония;Китай;Корея;Вьетнам;;Красный круг — символ солнца\r\n"
                + "CAPITALS;Столица Австралии?;Канберра;Сидней;Мельбурн;Перт;;\r\n"
                + "TEXTS;Кто написал «Войну и мир»?;Лев Толстой;Достоевский;Чехов;Тургенев;;\r\n"
                + "NATURE;Какое животное является самым крупным на планете Земля?;Синий кит;Африканский слон;Жираф;Белая акула;;Синий кит может достигать длины 30 метров.\r\n";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"quiz-template.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    /** Импорт CSV. */
    @PostMapping("/import")
    public String importCsv(
            @PathVariable Long id,
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "append") String mode,
            RedirectAttributes ra
    ) {
        MiniGame miniGame = miniGameService.findById(id);
        if (miniGame == null) return "redirect:/admin";

        if (file == null || file.isEmpty()) {
            ra.addAttribute("quizError", "file-empty");
            return "redirect:/admin/mini-game/" + id + "/quiz";
        }

        if (file.getSize() > 5L * 1024 * 1024) {
            ra.addAttribute("quizError", "file-too-big");
            return "redirect:/admin/mini-game/" + id + "/quiz";
        }

        int added = 0;
        List<String> errors = new ArrayList<>();

        try (Reader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {

            // Настраиваем парсер: очищаем заголовки от пробелов и BOM
            CSVFormat format = CSVFormat.DEFAULT.builder()
                    .setHeader()
                    .setSkipHeaderRecord(true)
                    .setIgnoreHeaderCase(true)
                    .setTrim(true)
                    .setDelimiter(';')
                    .build();

            try (CSVParser parser = format.parse(reader)) {
                // Исправляем заголовки, если в них затесались пробелы или BOM
                Map<String, Integer> headerMap = parser.getHeaderMap();
                Map<String, Integer> cleanHeaderMap = new HashMap<>();
                for (Map.Entry<String, Integer> entry : headerMap.entrySet()) {
                    String cleanKey = entry.getKey().replace("\uFEFF", "").trim();
                    cleanHeaderMap.put(cleanKey, entry.getValue());
                }

                int rowNum = 1;
                for (CSVRecord rec : parser) {
                    rowNum++;

                    // Берем значения по очищенным ключам
                    String topicStr = safeGet(rec, cleanHeaderMap, "topic");
                    String question = safeGet(rec, cleanHeaderMap, "question");
                    String correct = safeGet(rec, cleanHeaderMap, "correct");

                    if (question == null || question.isBlank() || correct == null || correct.isBlank()) {
                        errors.add("Строка " + rowNum + ": пустой вопрос или правильный ответ");
                        continue;
                    }

                    QuizTopic topic;
                    try {
                        topic = QuizTopic.valueOf(topicStr.toUpperCase().trim());
                    } catch (Exception e) {
                        errors.add("Строка " + rowNum + ": неизвестная тема «" + topicStr + "»");
                        continue;
                    }

                    if (quizQuestionService.isDuplicate(miniGame, question, null)) {
                        errors.add("Строка " + rowNum + ": дубликат вопроса — пропущено");
                        continue;
                    }

                    QuizQuestion q = new QuizQuestion(miniGame, topic, question.trim(), correct.trim());
                    q.setWrong1(blankToNull(safeGet(rec, cleanHeaderMap, "wrong1")));
                    q.setWrong2(blankToNull(safeGet(rec, cleanHeaderMap, "wrong2")));
                    q.setWrong3(blankToNull(safeGet(rec, cleanHeaderMap, "wrong3")));
                    q.setImageUrl(blankToNull(safeGet(rec, cleanHeaderMap, "imageUrl")));
                    q.setExplanation(blankToNull(safeGet(rec, cleanHeaderMap, "explanation")));

                    quizQuestionService.save(q, null);
                    added++;
                }
            }
        } catch (Exception e) {
            // ВЫВОДИМ ОШИБКУ В КОНСОЛЬ, ЧТОБЫ ПОНЯТЬ ПРИЧИНУ
            System.err.println("!!! ОШИБКА ПАРСИНГА CSV !!!");
            e.printStackTrace();
            ra.addAttribute("quizError", "parse-error");
            return "redirect:/admin/mini-game/" + id + "/quiz";
        }

        ra.addAttribute("quizSuccess", "imported");
        ra.addAttribute("importedCount", added);
        if (!errors.isEmpty()) {
            ra.addFlashAttribute("importErrors", errors);
        }
        return "redirect:/admin/mini-game/" + id + "/quiz";
    }

    // Обновленный метод safeGet, который работает с очищенной картой заголовков
    private String safeGet(CSVRecord rec, Map<String, Integer> headerMap, String col) {
        Integer index = headerMap.get(col);
        if (index != null && index < rec.size()) {
            return rec.get(index);
        }
        return null;
    }

    private String safeGet(CSVRecord rec, String col) {
        try {
            return rec.isMapped(col) ? rec.get(col) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String blankToNull(String v) {
        return (v == null || v.isBlank()) ? null : v;
    }
}