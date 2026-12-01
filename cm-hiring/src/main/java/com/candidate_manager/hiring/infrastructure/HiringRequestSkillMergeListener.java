package com.candidate_manager.hiring.infrastructure;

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
class HiringRequestSkillMergeListener {

    static final String QUEUE = "cm-hiring.skill-merged";

    private final IdempotentConsumer idempotentConsumer;
    private final NamedParameterJdbcTemplate jdbcTemplate;

    @RabbitListener(queues = QUEUE)
    void replaceMergedSkill(SkillMergedEvent event) {
        idempotentConsumer.runOnce(event.eventId(), QUEUE, () -> {
            MapSqlParameterSource parameters = new MapSqlParameterSource()
                    .addValue("customSkillId", event.customSkillId())
                    .addValue("catalogSkillId", event.catalogSkillId());
            int owners = jdbcTemplate.update("""
                    UPDATE hiring_request SET version = version + 1
                    WHERE id IN (SELECT hiring_request_id FROM hiring_request_skill WHERE skill_id = :customSkillId)
                    """, parameters);
            jdbcTemplate.update("""
                    INSERT INTO hiring_request_skill (hiring_request_id, skill_id)
                    SELECT hiring_request_id, :catalogSkillId FROM hiring_request_skill WHERE skill_id = :customSkillId
                    ON CONFLICT DO NOTHING
                    """, parameters);
            jdbcTemplate.update("DELETE FROM hiring_request_skill WHERE skill_id = :customSkillId", parameters);
            log.info("Replaced merged skill {} with {} in {} rows of hiring_request", event.customSkillId(), event.catalogSkillId(), owners);
        });
    }
}
