package fr.ttrainer.progress;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class ProgressController {
    private final ProgressService service;

    ProgressController(ProgressService service) { this.service = service; }

    @GetMapping("/progress")
    ProgressService.Progress progress(@AuthenticationPrincipal String user) { return service.progress(Long.parseLong(user)); }

    @PostMapping("/performances")
    @ResponseStatus(HttpStatus.CREATED)
    ProgressService.Result add(@AuthenticationPrincipal String user, @RequestBody ProgressService.Result body) {
        return service.add(Long.parseLong(user), body);
    }

    @DeleteMapping("/performances/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal String user, @PathVariable long id) { service.delete(Long.parseLong(user), id); }
}
