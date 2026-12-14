package com.gonza.quejugamos.groups;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Las salas del usuario: al abrir la app, vuelve a la sala en la que estaba. */
@RestController
@Profile("web")
public class MyRoomsController {

    private final RoomService rooms;

    public MyRoomsController(RoomService rooms) {
        this.rooms = rooms;
    }

    @GetMapping("/api/v1/me/rooms")
    public List<RoomView> mine(@AuthenticationPrincipal Jwt jwt) {
        return rooms.mine(Long.parseLong(jwt.getSubject()));
    }
}
