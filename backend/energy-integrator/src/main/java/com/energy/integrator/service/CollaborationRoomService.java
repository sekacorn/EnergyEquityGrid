package com.energy.integrator.service;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

/** A room is a private, temporary workspace for tabs belonging to one account. */
@Service
public class CollaborationRoomService {
    public record Room(String owner, String name) {}
    private static final int MAX_UPDATES = 50;
    private static final String AUTHOR = "Planner";
    private final Map<Room, State> rooms = new HashMap<>();

    private static class State {
        final Set<String> participants = new HashSet<>();
        final Deque<Map<String, String>> updates = new ArrayDeque<>();
    }

    public synchronized void join(Room room, String sessionId) {
        rooms.computeIfAbsent(room, key -> new State()).participants.add(sessionId);
    }

    public synchronized void leave(Room room, String sessionId) {
        State state = rooms.get(room);
        if (state == null) return;
        state.participants.remove(sessionId);
        if (state.participants.isEmpty()) rooms.remove(room);
    }

    public synchronized void addUpdate(Room room, String sessionId, String content) {
        State state = rooms.get(room);
        if (state == null || !state.participants.contains(sessionId)) return;
        if (state.updates.size() >= MAX_UPDATES) state.updates.removeFirst();
        state.updates.addLast(Map.of("author", AUTHOR, "content", content, "timestamp", Instant.now().toString()));
    }

    public synchronized Map<String, Object> getRoomState(Room room) {
        State state = rooms.get(room);
        return Map.of("room", room.name(),
                "participants", state == null ? List.of() : Collections.nCopies(state.participants.size(), AUTHOR),
                "updates", state == null ? List.of() : List.copyOf(state.updates));
    }
}
