package fr.ttrainer.activity;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/activities")
class ActivityController {
    private final ActivityService service;

    ActivityController(ActivityService service) { this.service = service; }

    @PostMapping("/import")
    ActivityService.ImportResult importFiles(@AuthenticationPrincipal String user, @RequestParam(name = "files", required = false) List<MultipartFile> files) {
        return service.importFiles(Long.parseLong(user), files);
    }

    @GetMapping
    List<ActivityService.Summary> list(@AuthenticationPrincipal String user) { return service.list(Long.parseLong(user)); }

    @GetMapping("/analysis")
    ActivityService.Analysis analysis(@AuthenticationPrincipal String user) { return service.analysis(Long.parseLong(user)); }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAll(@AuthenticationPrincipal String user) { service.deleteAll(Long.parseLong(user)); }
}
