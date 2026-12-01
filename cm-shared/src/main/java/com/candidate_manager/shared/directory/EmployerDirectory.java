package com.candidate_manager.shared.directory;

import java.util.Optional;
import java.util.UUID;

public interface EmployerDirectory {

    Optional<EmployerCard> findEmployerOfRecruiter(UUID recruiterUserId);

    Optional<RecruiterContact> findRecruiterContact(UUID recruiterUserId);
}
