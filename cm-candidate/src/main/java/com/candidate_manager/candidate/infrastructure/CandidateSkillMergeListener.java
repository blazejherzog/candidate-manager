package com.candidate_manager.candidate.infrastructure;

import com.candidate_manager.shared.config.messaging.consumer.IdempotentConsumer;
import com.candidate_manager.shared.event.SkillMergedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
class CandidateSkillMergeListener {

    static final String QUEUE = "cm-candidate.skill-merged";

    private final IdempotentConsumer idempotentConsumer;
    private final NamedParameterJdbcTemplate jdbcTemplate;

    @RabbitListener(queues = QUEUE)
    void replaceMergedSkill(SkillMergedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), QUEUE, () -> {
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("customSkillId", event.customSkillId())
                    .addValue("catalogSkillId", event.catalogSkillId());
            int owners = jdbcTemplate.update("""
                    UPDATE candidate SET version = version + 1
                    WHERE id IN (SELECT candidate_id FROM candidate_skill WHERE skill_id = :customSkillId)
                    """, parameters);
            jdbcTemplate.update("""
                    INSERT INTO candidate_skill (candidate_id, skill_id)
                    SELECT candidate_id, :catalogSkillId FROM candidate_skill WHERE skill_id = :customSkillId
                    ON CONFLICT DO NOTHING
                    """, parameters);
            jdbcTemplate.update("DELETE FROM candidate_skill WHERE skill_id = :customSkillId", parameters);
            log.info("Replaced merged skill {} with {} in {} rows of candidate", event.customSkillId(), event.catalogSkillId(), owners);
        });
    }
}
