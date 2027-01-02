package com.energy.integrator.websocket;

import com.energy.integrator.service.CollaborationRoomService;
import com.energy.integrator.service.CollaborationRoomService.Room;
import com.energy.integrator.websocket.RoomTickets.Grant;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class CollaborationWebSocketHandler extends TextWebSocketHandler implements SubProtocolCapable {
    private final ObjectMapper mapper;
    private final CollaborationRoomService rooms;
    private final Map<String, WebSocketSession> connections = new ConcurrentHashMap<>();
    private final Map<String, Room> memberships = new ConcurrentHashMap<>();

    public CollaborationWebSocketHandler(ObjectMapper mapper, CollaborationRoomService rooms) {
        this.mapper = mapper;
        this.rooms = rooms;
    }

    @Override
    public List<String> getSubProtocols() {
        return List.of(RoomTickets.PROTOCOL);
    }

    private Grant active(WebSocketSession session) {
        if (session.isOpen() && session.getAttributes().get(RoomTickets.GRANT) instanceof Grant grant
                && grant.expiry().isAfter(Instant.now())) return grant;
        close(session, CloseStatus.POLICY_VIOLATION);
        return null;
    }

    private void close(WebSocketSession session, CloseStatus status) {
        try {
            session.close(status);
        } catch (IOException ignored) {
            // Frames always require a live grant even if the network is unavailable.
        }
    }

    @Scheduled(fixedDelay = 10000)
    public void closeExpired() {
        connections.values().forEach(this::active);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        if (active(session) == null) return;
        session.setTextMessageSizeLimit(16384);
        connections.put(session.getId(), session);
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        Grant grant = active(session);
        if (grant == null || !connections.containsKey(session.getId())) return;
        JsonNode payload;
        try {
            payload = mapper.readTree(message.getPayload());
        } catch (JsonProcessingException e) {
            close(session, CloseStatus.BAD_DATA);
            return;
        }
        String id = session.getId();
        String type = payload.path("type").asText("");
        Room room;
        synchronized (session) {
            if (connections.get(id) != session) return;
            if ("join".equals(type)) {
                String name = payload.path("room").asText("").strip();
                if (name.isEmpty() || name.length() > 80 || memberships.containsKey(id)) {
                    close(session, CloseStatus.POLICY_VIOLATION);
                    return;
                }
                room = new Room(grant.account(), name);
                rooms.join(room, id);
                memberships.put(id, room);
            } else {
                room = memberships.get(id);
                String content = payload.path("content").asText("").strip();
                if (!"annotation".equals(type) || room == null || content.isEmpty() || content.length() > 2000) {
                    close(session, CloseStatus.POLICY_VIOLATION);
                    return;
                }
                rooms.addUpdate(room, id, content);
            }
        }
        broadcast(room);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws IOException {
        Room room;
        synchronized (session) {
            connections.remove(session.getId());
            room = memberships.remove(session.getId());
            if (room == null) return;
            rooms.leave(room, session.getId());
        }
        broadcast(room);
    }

    private void broadcast(Room room) throws IOException {
        var state = rooms.getRoomState(room);
        var message = new TextMessage(mapper.writeValueAsString(Map.of(
                "type", "state", "room", room.name(),
                "participants", state.get("participants"), "updates", state.get("updates"))));
        for (WebSocketSession peer : connections.values()) {
            if (!room.equals(memberships.get(peer.getId()))) continue;
            synchronized (peer) {
                Grant grant = active(peer);
                if (grant == null || !grant.account().equals(room.owner())) continue;
                try {
                    peer.sendMessage(message);
                } catch (IOException ex) {
                    close(peer, CloseStatus.SERVER_ERROR);
                }
            }
        }
    }
}
