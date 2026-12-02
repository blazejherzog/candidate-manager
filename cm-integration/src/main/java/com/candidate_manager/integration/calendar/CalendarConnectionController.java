package com.candidate_manager.integration.calendar;

import com.candidate_manager.integration.calendar.CalendarConnectionService.CalendarAuthorizationView;
import com.candidate_manager.integration.calendar.CalendarConnectionService.CalendarConnectionView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

@RestController
@PreAuthorize("hasRole('RECRUITER')")
@RequiredArgsConstructor
public class CalendarConnectionController {

    private final CalendarConnectionService connectionService;

    @GetMapping("/api/recruiter/calendar")
    public CalendarConnectionView status(Principal recruiter) {
        return connectionService.status(userIdOf(recruiter));
    }

    @PostMapping("/api/recruiter/calendar/authorization")
    public CalendarAuthorizationView startAuthorization(Principal recruiter) {
        return connectionService.startAuthorization(userIdOf(recruiter));
    }

    @PostMapping("/api/recruiter/calendar/connection")
    public CalendarConnectionView connect(@Valid @RequestBody ConnectCalendarRequest request, Principal recruiter) {
        return connectionService.connect(userIdOf(recruiter), request.code(), request.state());
    }

    @DeleteMapping("/api/recruiter/calendar/connection")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(Principal recruiter) {
        connectionService.disconnect(userIdOf(recruiter));
    }

    private static UUID userIdOf(Principal principal) {
        return UUID.fromString(principal.getName());
    }

    record ConnectCalendarRequest(@NotBlank @Size(max = 4000) String code, @NotBlank @Size(max = 64) String state) {
    }
}
