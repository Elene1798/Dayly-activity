package com.example.dailyactivity;

import com.example.dailyactivity.model.DrawRoom;
import com.example.dailyactivity.model.MiniGame;
import com.example.dailyactivity.model.MiniGameTask;
import com.example.dailyactivity.service.DrawRoomService;
import com.example.dailyactivity.service.MiniGameService;
import com.example.dailyactivity.service.MiniGameTaskService;
import jakarta.annotation.PreDestroy;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import com.example.dailyactivity.model.User;
import com.example.dailyactivity.repository.UserRepository;
import com.example.dailyactivity.service.DrawGuessProgressService;

import java.security.Principal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Controller
public class DrawGameController {

    private static final int ROUND_DURATION_SECONDS = 90;
    private static final int MAX_PLAYERS = 6;

    private final SimpMessagingTemplate messagingTemplate;
    private final DrawRoomService roomService;
    private final MiniGameService miniGameService;
    private final MiniGameTaskService taskService;
    private final UserRepository userRepository;
    private final DrawGuessProgressService drawGuessProgressService;

    private final Random random = new Random();


    private final ScheduledExecutorService roundScheduler =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(
                        runnable,
                        "draw-game-round-timer"
                );
                thread.setDaemon(true);
                return thread;
            });

    public DrawGameController(
            SimpMessagingTemplate messagingTemplate,
            DrawRoomService roomService,
            MiniGameService miniGameService,
            MiniGameTaskService taskService,
            UserRepository userRepository,
            DrawGuessProgressService drawGuessProgressService
    ) {
        this.messagingTemplate = messagingTemplate;
        this.roomService = roomService;
        this.miniGameService = miniGameService;
        this.taskService = taskService;
        this.userRepository = userRepository;
        this.drawGuessProgressService = drawGuessProgressService;
    }



    @PreDestroy
    public void shutdownScheduler() {
        roundScheduler.shutdownNow();
    }

    private String getSessionId(SimpMessageHeaderAccessor accessor) {
        return accessor == null ? null : accessor.getSessionId();
    }

    private User getAuthenticatedUser(
            SimpMessageHeaderAccessor accessor
    ) {
        if (accessor == null) {
            return null;
        }

        Principal principal = accessor.getUser();

        if (principal == null
                || principal.getName() == null
                || principal.getName().isBlank()) {
            return null;
        }

        return userRepository.findByUsername(principal.getName())
                .orElse(null);
    }

    private void sendToSession(
            String sessionId,
            Map<String, ?> payload
    ) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }

        SimpMessageHeaderAccessor accessor =
                SimpMessageHeaderAccessor.create(
                        SimpMessageType.MESSAGE
                );

        accessor.setSessionId(sessionId);
        accessor.setLeaveMutable(true);

        MessageHeaders headers = accessor.getMessageHeaders();

        messagingTemplate.convertAndSendToUser(
                sessionId,
                "/queue/draw",
                (Object) payload,
                headers
        );
    }

    private void sendRoomMessage(
            DrawRoom room,
            Map<String, Object> payload
    ) {
        if (room == null) {
            return;
        }

        messagingTemplate.convertAndSend(
                "/topic/draw/" + room.getRoomId(),
                (Object) payload
        );
    }

    private Map<String, Object> message(String type) {
        Map<String, Object> result = new HashMap<>();
        result.put("type", type);
        return result;
    }

    private Map<String, Object> errorMessage(String text) {
        Map<String, Object> error = message("error");
        error.put("message", text);
        return error;
    }

    private void sendError(String sessionId, String text) {
        sendToSession(sessionId, errorMessage(text));
    }

    private boolean isPlayer(DrawRoom room, String sessionId) {
        return room != null
                && sessionId != null
                && room.containsPlayer(sessionId);
    }

    // --------------------------------------------------
    // СОЗДАНИЕ КОМНАТЫ
    // --------------------------------------------------

    @MessageMapping("/draw/create")
    public void createRoom(SimpMessageHeaderAccessor accessor) {

        String sessionId = getSessionId(accessor);

        if (sessionId == null || sessionId.isBlank()) {
            return;
        }

        // Если игрок уже находится в другой комнате,
        // корректно удаляем его оттуда.
        for (DrawRoom oldRoom :
                roomService.getRoomsContainingPlayers()) {

            if (oldRoom.containsPlayer(sessionId)) {
                removePlayerFromRoom(
                        oldRoom.getRoomId(),
                        sessionId
                );
            }
        }

        DrawRoom room = roomService.createRoom(sessionId);

        Map<String, Object> response = message("room_created");
        response.put("roomId", room.getRoomId());
        response.put("role", "painter");

        sendToSession(sessionId, response);
        sendRoomState(room);
    }

    // --------------------------------------------------
    // ПРИСОЕДИНЕНИЕ К КОМНАТЕ
    // --------------------------------------------------

    @MessageMapping("/draw/{roomId}/join")
    public void joinRoom(
            @DestinationVariable String roomId,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);

        if (sessionId == null || sessionId.isBlank()) {
            return;
        }

        DrawRoom room = roomService.getRoom(roomId);

        if (room == null) {
            sendError(
                    sessionId,
                    "Комната не найдена. Проверь код и попробуй ещё раз."
            );
            return;
        }

        synchronized (room) {

            if (roomService.getRoom(roomId) != room) {
                sendError(sessionId, "Комната больше не существует.");
                return;
            }

            if (room.containsPlayer(sessionId)) {
                sendJoined(room, sessionId);
                sendChatHistory(room, sessionId);
                sendRoomState(room);
                return;
            }

            if (room.isFull()) {
                sendError(sessionId, "В комнате уже 6 игроков.");
                return;
            }

            // Не допускаем одновременного участия одной сессии
            // в нескольких комнатах.
            for (DrawRoom otherRoom :
                    roomService.getRoomsContainingPlayers()) {

                if (otherRoom != room
                        && otherRoom.containsPlayer(sessionId)) {
                    removePlayerFromRoom(
                            otherRoom.getRoomId(),
                            sessionId
                    );
                }
            }

            if (!room.addPlayer(sessionId)) {
                sendError(sessionId, "Не удалось присоединиться к комнате.");
                return;
            }

            sendJoined(room, sessionId);
            sendChatHistory(room, sessionId);
            sendRoomState(room);

            sendRoomMessage(room, message("clear"));

            // ВАЖНО: игра начинается уже при двух участниках,
            // а не только после заполнения всех шести мест.
            if (room.canStartGame() && !room.isRoundActive()) {
                startRound(room);
            }
        }
    }

    private void sendJoined(DrawRoom room, String sessionId) {

        Map<String, Object> joined = message("joined");
        joined.put("roomId", room.getRoomId());

        joined.put(
                "role",
                sessionId.equals(room.getPainterSessionId())
                        ? "painter"
                        : "guesser"
        );

        sendToSession(sessionId, joined);
    }

    // --------------------------------------------------
    // СОСТОЯНИЕ КОМНАТЫ И СПИСОК ИГРОКОВ
    // --------------------------------------------------

    private void sendRoomState(DrawRoom room) {

        if (room == null) {
            return;
        }

        List<String> sessionIds = room.getPlayerSessionIds();

        Map<String, Object> state = message("room_state");

        List<Map<String, Object>> players = new ArrayList<>();

        for (int i = 0; i < sessionIds.size(); i++) {

            String playerId = sessionIds.get(i);

            boolean painter =
                    playerId.equals(room.getPainterSessionId());

            Map<String, Object> player = new HashMap<>();

            player.put("number", i + 1);
            player.put("role", painter ? "painter" : "guesser");
            player.put("name", "Игрок " + (i + 1));
            player.put("isPainter", painter);

            players.add(player);
        }

        state.put("players", players);
        state.put("playerCount", players.size());
        state.put("maxPlayers", MAX_PLAYERS);
        state.put("waitingForPlayers", players.size() < 2);

        sendRoomMessage(room, state);

        // Каждому участнику отправляем его текущую роль.
        for (String playerId : sessionIds) {

            Map<String, Object> role = message("role_changed");

            role.put(
                    "role",
                    playerId.equals(room.getPainterSessionId())
                            ? "painter"
                            : "guesser"
            );

            sendToSession(playerId, role);
        }
    }

    // --------------------------------------------------
    // ЗАПУСК РАУНДА
    // --------------------------------------------------


    private void startRound(DrawRoom room) {

        synchronized (room) {

            if (roomService.getRoom(room.getRoomId()) != room
                    || !room.canStartGame()
                    || !room.hasPainter()
                    || room.isRoundActive()) {
                return;
            }

            long version = room.nextRoundVersion();

            room.setPaused(false);
            room.setRemainingSeconds(ROUND_DURATION_SECONDS);
            room.setRoundEndsAtMillis(0);

            List<MiniGame> games =
                    miniGameService.findAllActiveByType("DRAW_AND_GUESS");

            if (games == null || games.isEmpty()) {
                room.setRoundActive(false);
                sendRoomMessage(
                        room,
                        errorMessage("Нет активных игр «Рисуй и угадывай».")
                );
                return;
            }

            Map<String, String> uniqueWords = new LinkedHashMap<>();

            for (MiniGame game : games) {

                List<MiniGameTask> tasks =
                        taskService.findActiveByGame(game);

                if (tasks == null) {
                    continue;
                }

                for (MiniGameTask task : tasks) {

                    String word = task.getAnswer() != null
                            && !task.getAnswer().isBlank()
                            ? task.getAnswer().trim()
                            : task.getContent();

                    if (word == null || word.isBlank()) {
                        continue;
                    }

                    word = word.trim().replaceAll("\\s+", " ");

                    String key = normalizeWord(word);

                    if (!key.isBlank()) {
                        uniqueWords.putIfAbsent(key, word);
                    }
                }
            }

            if (uniqueWords.isEmpty()) {
                room.setRoundActive(false);
                sendRoomMessage(
                        room,
                        errorMessage("Нет слов для рисования.")
                );
                return;
            }

            List<String> availableKeys = new ArrayList<>();

            String previousKey = normalizeWord(room.getCurrentWord());

            for (String key : uniqueWords.keySet()) {
                if (!room.getUsedWords().contains(key)) {
                    availableKeys.add(key);
                }
            }

            if (availableKeys.isEmpty()) {

                room.getUsedWords().clear();

                for (String key : uniqueWords.keySet()) {
                    if (!key.equals(previousKey)) {
                        availableKeys.add(key);
                    }
                }

                if (availableKeys.isEmpty()) {
                    availableKeys.addAll(uniqueWords.keySet());
                }
            }

            String selectedKey = availableKeys.get(
                    random.nextInt(availableKeys.size())
            );

            String word = uniqueWords.get(selectedKey);

            room.getUsedWords().add(selectedKey);
            room.setCurrentWord(word);
            room.setRoundActive(true);
            room.setPaused(false);
            room.setRemainingSeconds(ROUND_DURATION_SECONDS);

            room.setRoundEndsAtMillis(
                    System.currentTimeMillis()
                            + ROUND_DURATION_SECONDS * 1000L
            );

            // Формируем сообщение с новым словом.
            Map<String, Object> wordMessage = message("word");
            wordMessage.put("word", word);

            // Формируем сообщение о начале раунда.
            Map<String, Object> roundMessage = message("round_started");
            roundMessage.put("duration", ROUND_DURATION_SECONDS);
            roundMessage.put(
                    "painterIndex",
                    room.getPlayerSessionIds().indexOf(
                            room.getPainterSessionId()
                    )
            );

            // Сначала отправляем состояние и роли игроков.
            sendRoomMessage(room, roundMessage);

            // Затем отправляем слово художнику.
            sendToSession(room.getPainterSessionId(), wordMessage);

            // Запускаем таймер раунда.
            roundScheduler.schedule(
                    () -> finishRoundByTimeout(room, version),
                    ROUND_DURATION_SECONDS,
                    TimeUnit.SECONDS
            );
        }
    }


    private String normalizeWord(String word) {

        if (word == null) {
            return "";
        }

        return word.trim()
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
    }

    // --------------------------------------------------
    // ЗАВЕРШЕНИЕ ПО ТАЙМЕРУ
    // --------------------------------------------------

    private void finishRoundByTimeout(
            DrawRoom room,
            long expectedVersion
    ) {
        synchronized (room) {

            if (roomService.getRoom(room.getRoomId()) != room
                    || !room.isRoundActive()
                    || room.isPaused()
                    || room.getRoundVersion() != expectedVersion) {
                return;
            }

            room.setRoundActive(false);
            room.nextRoundVersion();
            room.setPaused(false);
            room.setRoundEndsAtMillis(0);

            Map<String, Object> timeout = message("round_skipped");
            timeout.put("word", room.getCurrentWord());
            timeout.put("timeout", true);

            sendRoomMessage(room, timeout);

            // По окончании времени художник меняется.
            movePainterAndStartRound(room);
        }
    }

    // --------------------------------------------------
    // СМЕНА ХУДОЖНИКА
    // --------------------------------------------------

    private void movePainterAndStartRound(DrawRoom room) {

        synchronized (room) {

            if (roomService.getRoom(room.getRoomId()) != room) {
                return;
            }

            if (!room.canStartGame()) {
                room.setRoundActive(false);
                room.setPaused(false);
                room.setCurrentWord(null);
                room.setRoundEndsAtMillis(0);

                sendRoomMessage(room, message("clear"));
                sendRoomState(room);
                return;
            }

            room.moveToNextPainter();

            room.setRoundActive(false);
            room.setPaused(false);
            room.setCurrentWord(null);
            room.setRoundEndsAtMillis(0);

            sendRoomMessage(room, message("clear"));
            sendRoomState(room);

            startRound(room);
        }
    }

    // --------------------------------------------------
    // ПАУЗА И ПРОДОЛЖЕНИЕ
    // --------------------------------------------------

    @MessageMapping("/draw/{roomId}/pause")
    public void togglePause(
            @DestinationVariable String roomId,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);
        DrawRoom room = roomService.getRoom(roomId);

        if (room == null || !isPlayer(room, sessionId)) {
            return;
        }

        synchronized (room) {

            if (!room.isRoundActive()) {
                return;
            }

            if (!room.isPaused()) {

                long millisLeft =
                        room.getRoundEndsAtMillis()
                                - System.currentTimeMillis();

                int secondsLeft =
                        (int) Math.ceil(millisLeft / 1000.0);

                if (secondsLeft <= 0) {
                    return;
                }

                room.setRemainingSeconds(secondsLeft);
                room.setPaused(true);
                room.nextRoundVersion();

                Map<String, Object> paused = message("round_paused");
                paused.put("remainingSeconds", secondsLeft);

                sendRoomMessage(room, paused);

            } else {

                int secondsLeft = room.getRemainingSeconds();

                if (secondsLeft <= 0) {
                    return;
                }

                room.setPaused(false);

                room.setRoundEndsAtMillis(
                        System.currentTimeMillis()
                                + secondsLeft * 1000L
                );

                long version = room.nextRoundVersion();

                Map<String, Object> resumed = message("round_resumed");
                resumed.put("remainingSeconds", secondsLeft);

                sendRoomMessage(room, resumed);

                roundScheduler.schedule(
                        () -> finishRoundByTimeout(room, version),
                        secondsLeft,
                        TimeUnit.SECONDS
                );
            }
        }
    }

    // --------------------------------------------------
    // РИСОВАНИЕ
    // --------------------------------------------------

    @MessageMapping("/draw/{roomId}/stroke")
    public void handleStroke(
            @DestinationVariable String roomId,
            @Payload Map<String, Object> point,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);
        DrawRoom room = roomService.getRoom(roomId);

        if (room == null || point == null) {
            return;
        }

        synchronized (room) {

            if (!room.isRoundActive()
                    || room.isPaused()
                    || sessionId == null
                    || !sessionId.equals(room.getPainterSessionId())) {
                return;
            }

            Double x = decimalNumber(point.get("x"));
            Double y = decimalNumber(point.get("y"));

            if (x == null || y == null) {
                return;
            }

            Map<String, Object> stroke = message("stroke");

            stroke.put("x", Math.max(0.0, Math.min(1.0, x)));
            stroke.put("y", Math.max(0.0, Math.min(1.0, y)));

            stroke.put(
                    "start",
                    Boolean.TRUE.equals(point.get("start"))
            );

            stroke.put(
                    "eraser",
                    Boolean.TRUE.equals(point.get("eraser"))
            );

            sendRoomMessage(room, stroke);
        }
    }

    private Double decimalNumber(Object value) {

        if (value == null) {
            return null;
        }

        try {
            double result = value instanceof Number number
                    ? number.doubleValue()
                    : Double.parseDouble(value.toString());

            return Double.isFinite(result) ? result : null;

        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @MessageMapping("/draw/{roomId}/clear")
    public void clearCanvas(
            @DestinationVariable String roomId,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);
        DrawRoom room = roomService.getRoom(roomId);

        if (room == null) {
            return;
        }

        synchronized (room) {

            if (!room.isRoundActive()
                    || room.isPaused()
                    || sessionId == null
                    || !sessionId.equals(room.getPainterSessionId())) {
                return;
            }

            sendRoomMessage(room, message("clear"));
        }
    }


    // --------------------------------------------------
    // ЧАТ ИГРОКОВ
    // --------------------------------------------------
    @MessageMapping("/draw/{roomId}/chat")
    public void handleChatMessage(
            @DestinationVariable String roomId,
            @Payload Map<String, String> payload,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);
        DrawRoom room = roomService.getRoom(roomId);

        if (room == null || payload == null) {
            return;
        }

        synchronized (room) {

            if (!isPlayer(room, sessionId)) {
                return;
            }

            if (sessionId.equals(room.getPainterSessionId())) {
                sendError(sessionId, "Художник не может писать в чат.");
                return;
            }

            String text = payload.get("text");

            if (text == null) {
                return;
            }

            text = text.trim();

            if (text.isEmpty() || text.length() > 200) {
                sendError(sessionId,
                        "Сообщение должно содержать от 1 до 200 символов.");
                return;
            }

            int playerIndex =
                    room.getPlayerSessionIds().indexOf(sessionId);

            Map<String, Object> chatMessage = message("chat_message");
            chatMessage.put("name", "Игрок " + (playerIndex + 1));
            chatMessage.put("text", text);
            chatMessage.put("timestamp", System.currentTimeMillis());

            boolean correct = room.isRoundActive()
                    && !room.isPaused()
                    && room.getCurrentWord() != null
                    && normalizeWord(text).equals(
                    normalizeWord(room.getCurrentWord())
            );

            chatMessage.put("guess", room.isRoundActive());

            room.addChatMessage(chatMessage);
            sendRoomMessage(room, chatMessage);

            if (room.isRoundActive()) {
                Map<String, Object> result = message("guess_result");
                result.put("correct", correct);
                result.put("guess", text);

                sendRoomMessage(room, result);
            }

            if (correct) {

                // Засчитываем угаданное слово авторизованному игроку.
                User user = getAuthenticatedUser(accessor);

                if (user != null) {
                    drawGuessProgressService.recordCorrectGuess(user);
                }

                room.setRoundActive(false);
                room.setPaused(false);
                room.setRoundEndsAtMillis(0);
                room.nextRoundVersion();

                Map<String, Object> won = message("round_won");
                won.put("word", room.getCurrentWord());
                won.put("winner", "Игрок " + (playerIndex + 1));

                sendRoomMessage(room, won);

                movePainterAndStartRound(room);
            }
        }
    }


    private void sendChatHistory(DrawRoom room, String sessionId) {

        if (room == null || sessionId == null) {
            return;
        }

        Map<String, Object> history = message("chat_history");
        history.put("messages", room.getChatMessages());

        sendToSession(sessionId, history);
    }


    // --------------------------------------------------
    // УГАДЫВАНИЕ
    // --------------------------------------------------

    @MessageMapping("/draw/{roomId}/guess")
    public void handleGuess(
            @DestinationVariable String roomId,
            @Payload Map<String, String> payload,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);
        DrawRoom room = roomService.getRoom(roomId);

        if (room == null || payload == null) {
            return;
        }

        synchronized (room) {

            if (!room.isRoundActive()
                    || room.isPaused()
                    || !isPlayer(room, sessionId)
                    || sessionId.equals(room.getPainterSessionId())) {
                return;
            }

            String guess = payload.get("text");

            if (guess == null) {
                return;
            }

            guess = guess.trim();

            if (guess.isEmpty() || guess.length() > 200) {
                return;
            }

            int playerIndex = room.getPlayerSessionIds().indexOf(sessionId);

            Map<String, Object> chatMessage = message("chat_message");
            chatMessage.put("name", "Игрок " + (playerIndex + 1));
            chatMessage.put("text", guess);
            chatMessage.put("timestamp", System.currentTimeMillis());
            chatMessage.put("guess", true);

            room.addChatMessage(chatMessage);
            sendRoomMessage(room, chatMessage);

            boolean correct = guess != null
                    && room.getCurrentWord() != null
                    && normalizeWord(guess).equals(
                    normalizeWord(room.getCurrentWord())
            );

            Map<String, Object> result = message("guess_result");
            result.put("correct", correct);
            result.put("guess", guess == null ? "" : guess);

            sendRoomMessage(room, result);

            if (correct) {

                User user = getAuthenticatedUser(accessor);

                if (user != null) {
                    drawGuessProgressService.recordCorrectGuess(user);
                }

                room.setRoundActive(false);
                room.setPaused(false);
                room.setRoundEndsAtMillis(0);
                room.nextRoundVersion();

                Map<String, Object> won = message("round_won");
                won.put("word", room.getCurrentWord());

                int winnerIndex =
                        room.getPlayerSessionIds().indexOf(sessionId);

                won.put("winner", "Игрок " + (winnerIndex + 1));

                sendRoomMessage(room, won);

                movePainterAndStartRound(room);
            }
        }
    }

    // --------------------------------------------------
    // ПРОПУСК СЛОВА
    // --------------------------------------------------

    @MessageMapping("/draw/{roomId}/skip")
    public void skipWord(
            @DestinationVariable String roomId,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);
        DrawRoom room = roomService.getRoom(roomId);

        if (room == null) {
            return;
        }

        synchronized (room) {

            if (!room.isRoundActive()
                    || room.isPaused()
                    || sessionId == null
                    || !sessionId.equals(room.getPainterSessionId())) {
                return;
            }

            room.setRoundActive(false);
            room.setPaused(false);
            room.setRoundEndsAtMillis(0);
            room.nextRoundVersion();

            Map<String, Object> skipped = message("round_skipped");
            skipped.put("word", room.getCurrentWord());
            skipped.put("timeout", false);

            sendRoomMessage(room, skipped);

            // При ручном пропуске художник остаётся прежним.
            startRound(room);
        }
    }

    // --------------------------------------------------
    // СЛЕДУЮЩИЙ РАУНД
    // --------------------------------------------------

    @MessageMapping("/draw/{roomId}/next")
    public void nextWord(
            @DestinationVariable String roomId,
            SimpMessageHeaderAccessor accessor
    ) {
        // Следующий раунд запускается сервером автоматически.
        // Старый обработчик оставлен для совместимости с клиентом.
    }

    // --------------------------------------------------
    // ВЫХОД ИГРОКА
    // --------------------------------------------------

    @MessageMapping("/draw/{roomId}/leave")
    public void leaveRoom(
            @DestinationVariable String roomId,
            SimpMessageHeaderAccessor accessor
    ) {
        String sessionId = getSessionId(accessor);

        if (sessionId == null || sessionId.isBlank()) {
            return;
        }

        removePlayerFromRoom(roomId, sessionId);

        sendToSession(sessionId, message("left"));
    }

    private void removePlayerFromRoom(
            String roomId,
            String sessionId
    ) {
        DrawRoom room = roomService.getRoom(roomId);

        if (room == null || sessionId == null) {
            return;
        }

        synchronized (room) {

            // Защита от повторного удаления.
            if (!room.containsPlayer(sessionId)) {
                return;
            }

            boolean wasPainter =
                    sessionId.equals(room.getPainterSessionId());

            // DrawRoom самостоятельно назначает следующего художника.
            room.removePlayer(sessionId);

            // Если комната опустела, полностью удаляем её.
            if (room.getPlayerCount() == 0) {

                room.setRoundActive(false);
                room.setPaused(false);
                room.setCurrentWord(null);
                room.setRoundEndsAtMillis(0);
                room.nextRoundVersion();
                room.clearChatMessages();

                roomService.removeRoom(roomId);
                return;
            }

            if (wasPainter) {

                // Останавливаем предыдущий раунд.
                room.setRoundActive(false);
                room.setPaused(false);
                room.setCurrentWord(null);
                room.setRoundEndsAtMillis(0);
                room.nextRoundVersion();

                // Следующий художник уже назначен в removePlayer().
                sendRoomMessage(room, message("clear"));

                sendRoomState(room);

                // Если осталось минимум два игрока,
                // автоматически запускаем новый раунд.
                if (room.canStartGame()) {
                    startRound(room);
                }

            } else {

                // Если ушёл угадывающий и художник остался один,
                // завершаем текущий раунд.
                if (!room.canStartGame() && room.isRoundActive()) {

                    room.setRoundActive(false);
                    room.setPaused(false);
                    room.setCurrentWord(null);
                    room.setRoundEndsAtMillis(0);
                    room.nextRoundVersion();

                    sendRoomMessage(room, message("clear"));
                }

                sendRoomState(room);
            }

            Map<String, Object> left = message("player_left");
            left.put("playerCount", room.getPlayerCount());
            left.put("maxPlayers", MAX_PLAYERS);

            sendRoomMessage(room, left);
        }
    }

    // --------------------------------------------------
    // АВТОМАТИЧЕСКОЕ УДАЛЕНИЕ ПРИ ОТКЛЮЧЕНИИ WEBSOCKET
    // --------------------------------------------------

    @EventListener
    public void handleWebSocketDisconnect(SessionDisconnectEvent event) {

        String sessionId = event.getSessionId();

        if (sessionId == null || sessionId.isBlank()) {
            return;
        }

        for (DrawRoom room :
                roomService.getRoomsContainingPlayers()) {

            if (room.containsPlayer(sessionId)) {
                removePlayerFromRoom(
                        room.getRoomId(),
                        sessionId
                );
            }
        }
    }
}