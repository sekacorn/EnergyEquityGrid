package com.energy.integrator.controller;

import com.energy.integrator.service.CollaborationRoomService;
import com.energy.integrator.service.CollaborationRoomService.Room;
import com.energy.integrator.websocket.RoomTickets;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/collaboration")
public class CollaborationController {
    private final CollaborationRoomService rooms;
    private final RoomTickets tickets;

    public CollaborationController(CollaborationRoomService rooms, RoomTickets tickets) {
        this.rooms = rooms;
        this.tickets = tickets;
    }

    @PostMapping("/tickets")
    public ResponseEntity<RoomTickets.Ticket> ticket(Authentication auth, @RequestHeader("Origin") String origin) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(tickets.issue(auth, origin));
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "collaboration"));
    }

    @GetMapping("/rooms/{room}")
    public ResponseEntity<Map<String, Object>> getRoomState(@PathVariable String room, Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(rooms.getRoomState(new Room(auth.getName(), room)));
    }
}
