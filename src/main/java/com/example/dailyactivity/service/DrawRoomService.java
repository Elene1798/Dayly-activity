package com.example.dailyactivity.service;

import com.example.dailyactivity.model.DrawRoom;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DrawRoomService {

    private final Map<String, DrawRoom> rooms = new ConcurrentHashMap<>();

    public DrawRoom createRoom(String creatorSessionId) {
        String roomId;

        do {
            roomId = UUID.randomUUID()
                    .toString()
                    .replace("-", "")
                    .substring(0, 6)
                    .toUpperCase();
        } while (rooms.containsKey(roomId));

        DrawRoom room = new DrawRoom(roomId);
        room.addPlayer(creatorSessionId);

        room.setPainterSessionId(creatorSessionId);

        rooms.put(roomId, room);

        return room;
    }

    public DrawRoom getRoom(String roomId) {
        if (roomId == null) {
            return null;
        }

        return rooms.get(roomId.trim().toUpperCase());
    }

    public void removeRoom(String roomId) {
        if (roomId != null) {
            rooms.remove(roomId.trim().toUpperCase());
        }
    }

    /**
     * Удаляет игрока из комнаты.
     * Возвращает комнату, из которой он был удалён.
     */
    public DrawRoom leaveRoom(String roomId, String sessionId) {
        DrawRoom room = getRoom(roomId);

        if (room == null || sessionId == null) {
            return null;
        }

        synchronized (room) {
            if (!room.removePlayer(sessionId)) {
                return null;
            }

            if (room.getPlayerCount() == 0) {
                rooms.remove(room.getRoomId(), room);
            }

            return room;
        }
    }

    /**
     * Удаляет сессию из всех комнат.
     * Используется при создании новой комнаты и отключении WebSocket.
     */
    public String leaveAllRooms(String sessionId) {
        if (sessionId == null) {
            return null;
        }

        for (DrawRoom room : rooms.values()) {
            synchronized (room) {
                if (!room.getPlayerSessionIds().contains(sessionId)) {
                    continue;
                }

                String roomId = room.getRoomId();

                room.removePlayer(sessionId);

                if (room.getPlayerCount() == 0) {
                    rooms.remove(roomId, room);
                }

                return roomId;
            }
        }

        return null;
    }

    public List<DrawRoom> getRoomsContainingPlayers() {
        return new java.util.ArrayList<>(rooms.values());
    }
}