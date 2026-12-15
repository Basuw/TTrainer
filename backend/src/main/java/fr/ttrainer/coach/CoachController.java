package fr.ttrainer.coach;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/coach")
class CoachController {
    record Ask(String text) {}

    private final CoachService service;

    CoachController(CoachService service) { this.service = service; }

    @GetMapping
    CoachService.Status status(@AuthenticationPrincipal String user) { return service.status(Long.parseLong(user)); }

    @PostMapping("/messages")
    List<CoachService.Message> send(@AuthenticationPrincipal String user, @RequestBody Ask body) {
        return service.send(Long.parseLong(user), body.text());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clear(@AuthenticationPrincipal String user) { service.clear(Long.parseLong(user)); }
}
