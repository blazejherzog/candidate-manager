package com.candidate_manager.notification.web;

import com.candidate_manager.notification.application.NotificationPage;
import com.candidate_manager.notification.application.NotificationService;
import com.candidate_manager.notification.application.NotificationView;
import com.candidate_manager.notification.application.UnreadNotificationCount;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    static final int MAX_PAGE_SIZE = 50;
    static final int MAX_PAGE_NUMBER = 10_000;

    private final NotificationService notificationService;

    @GetMapping
    public NotificationPage listOwn(@RequestParam(defaultValue = "0") @Min(0) @Max(MAX_PAGE_NUMBER) int page,
                                         @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
                                         Principal user) {
        return notificationService.list(userIdOf(user), page, size);
    }

    @GetMapping("/unread-count")
    public UnreadNotificationCount countUnread(Principal user) {
        return notificationService.countUnread(userIdOf(user));
    }

    @PostMapping("/{id}/read")
    public NotificationView markRead(@PathVariable UUID id, Principal user) {
        return notificationService.markRead(userIdOf(user), id);
    }

    @PostMapping("/read-all")
    public UnreadNotificationCount markAllRead(Principal user) {
        return notificationService.markAllRead(userIdOf(user));
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }
}
