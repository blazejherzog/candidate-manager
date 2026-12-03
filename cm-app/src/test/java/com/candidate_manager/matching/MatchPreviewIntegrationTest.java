package com.candidate_manager.matching;

import com.candidate_manager.TestcontainersConfiguration;
import com.candidate_manager.hiring.application.HiringRequestDetails;
import com.candidate_manager.hiring.application.HiringRequestService;
import com.candidate_manager.matching.MatchingTestData.ProfileSpec;
import com.candidate_manager.matching.MatchingTestData.RequestSpec;
import com.candidate_manager.shared.profile.EducationLevel;
import com.candidate_manager.shared.profile.ExperienceRange;
import com.candidate_manager.shared.profile.WorkMode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.candidate_manager.matching.MatchingTestData.BOCHNIA;
import static com.candidate_manager.matching.MatchingTestData.GDANSK;
import static com.candidate_manager.matching.MatchingTestData.KRAKOW;
import static com.candidate_manager.matching.MatchingTestData.WIELICZKA;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class MatchPreviewIntegrationTest {

    private static final String FIELD_OF_STUDY = "0613";

    @Autowired
    private MatchingTestData data;

    @Autowired
    private HiringRequestService hiringRequestService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void showsHowManyCandidatesEachRequirementLeavesAndAgreesWithMatchingAfterPublication() throws Exception {
        List<String> skills = data.uniqueSkills(5);
        List<String> threeSkills = skills.subList(0, 3);
        for (int index = 0; index < 6; index++) {
            data.candidateWith(qualified(ProfileSpec.onsiteIn(KRAKOW, threeSkills)));
        }
        data.candidateWith(ProfileSpec.onsiteIn(KRAKOW, skills.subList(0, 4)));
        data.candidateWith(qualified(ProfileSpec.onsiteIn(WIELICZKA, skills)));
        data.candidateWith(qualified(ProfileSpec.onsiteIn(BOCHNIA, threeSkills)));
        data.candidateWith(qualified(ProfileSpec.onsiteIn(BOCHNIA, threeSkills)));
        data.candidateWith(ProfileSpec.onsiteIn(GDANSK, threeSkills).relocating()
                .withEducation(EducationLevel.MASTER, FIELD_OF_STUDY, ExperienceRange.LESS_THAN_ONE_YEAR));
        data.candidateWith(qualified(ProfileSpec.onsiteIn(KRAKOW, skills.subList(0, 2))));
        data.candidateWith(new ProfileSpec(skills, KRAKOW, false, Set.of(), null, null, null));
        UUID recruiter = data.recruiter();
        HiringRequestDetails draft = data.draftRequest(recruiter, new RequestSpec(skills, WorkMode.ONSITE, KRAKOW, 25,
                EducationLevel.BACHELOR, Set.of(FIELD_OF_STUDY), ExperienceRange.ONE_TO_THREE_YEARS));

        preview(recruiter, draft.id())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skillsSet").value(true))
                .andExpect(jsonPath("$.locationSet").value(true))
                .andExpect(jsonPath("$.stages[*].criterion").value(org.hamcrest.Matchers.contains("SKILLS", "LOCATION", "EDUCATION", "EXPERIENCE")))
                .andExpect(jsonPath("$.stages[*].candidates").value(org.hamcrest.Matchers.contains(11, 9, 8, 7)))
                .andExpect(jsonPath("$.result.candidates").value(7))
                .andExpect(jsonPath("$.biggestDrop").value("LOCATION"));

        hiringRequestService.publish(recruiter, draft.id(), draft.version());
        data.relayAndAwait(() -> data.matchedCandidateUsers(draft.id()).size() == 7);
        assertThat(data.matchedCandidateUsers(draft.id())).hasSize(7);
        preview(recruiter, draft.id()).andExpect(status().isConflict());
    }

    @Test
    void hidesCountsSmallerThanFiveButShowsZero() throws Exception {
        List<String> skills = data.uniqueSkills(1);
        for (int index = 0; index < 3; index++) {
            data.candidateWith(ProfileSpec.remoteIn(KRAKOW, skills));
        }
        UUID recruiter = data.recruiter();
        HiringRequestDetails threeCandidates = data.draftRequest(recruiter, RequestSpec.remote(skills));
        HiringRequestDetails nobody = data.draftRequest(recruiter, RequestSpec.remote(data.uniqueSkills(1)));

        preview(recruiter, threeCandidates.id())
                .andExpect(jsonPath("$.result.criterion").value("LOCATION"))
                .andExpect(jsonPath("$.result.candidates").doesNotExist())
                .andExpect(jsonPath("$.result.fewerThanFive").value(true));
        preview(recruiter, nobody.id())
                .andExpect(jsonPath("$.result.candidates").value(0))
                .andExpect(jsonPath("$.result.fewerThanFive").value(false));
    }

    @Test
    void stopsAtSkillsUntilTheLocationIsChosenAndAsksForSkillsFirst() throws Exception {
        UUID recruiter = data.recruiter();
        HiringRequestDetails withoutLocation = data.draftRequest(recruiter,
                new RequestSpec(data.uniqueSkills(2), WorkMode.ONSITE, null, null, null, Set.of(), null));
        HiringRequestDetails withoutSkills = data.draftRequest(recruiter, RequestSpec.remote(List.of()));

        preview(recruiter, withoutLocation.id())
                .andExpect(jsonPath("$.locationSet").value(false))
                .andExpect(jsonPath("$.stages[*].criterion").value(org.hamcrest.Matchers.contains("SKILLS")));
        preview(recruiter, withoutSkills.id())
                .andExpect(jsonPath("$.skillsSet").value(false))
                .andExpect(jsonPath("$.stages").isEmpty());
    }

    @Test
    void showsThePreviewOnlyToTheOwner() throws Exception {
        UUID recruiter = data.recruiter();
        HiringRequestDetails draft = data.draftRequest(recruiter, RequestSpec.remote(data.uniqueSkills(1)));

        preview(data.recruiter(), draft.id()).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/hiring-requests/" + draft.id() + "/match-preview")
                .with(jwt().jwt(token -> token.subject(recruiter.toString())).authorities(new SimpleGrantedAuthority("ROLE_CANDIDATE"))))
                .andExpect(status().isForbidden());
    }

    private static ProfileSpec qualified(ProfileSpec profile) {
        return profile.withEducation(EducationLevel.MASTER, FIELD_OF_STUDY, ExperienceRange.THREE_TO_FIVE_YEARS);
    }

    private ResultActions preview(UUID recruiter, UUID hiringRequestId) throws Exception {
        return mockMvc.perform(get("/api/hiring-requests/" + hiringRequestId + "/match-preview").with(recruiterToken(recruiter)));
    }

    private static RequestPostProcessor recruiterToken(UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString())).authorities(new SimpleGrantedAuthority("ROLE_RECRUITER"));
    }
}
