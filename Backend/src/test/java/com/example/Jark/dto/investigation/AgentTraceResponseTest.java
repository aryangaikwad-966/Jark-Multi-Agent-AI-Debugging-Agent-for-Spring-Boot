package com.example.Jark.dto.investigation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import com.example.Jark.entity.AgentTrace;
import com.example.Jark.entity.Investigation;

/**
 * The SSE trace stream is repository-scoped, so the frontend can only tell
 * traces apart by investigation when the payload carries the investigation
 * id. This pins that {@link AgentTraceResponse#from} includes it.
 */
class AgentTraceResponseTest {

    @Test
    void from_ShouldCarryInvestigationId() {
        Investigation investigation = new Investigation();
        investigation.setId(7L);
        AgentTrace trace = new AgentTrace();
        trace.setId(3L);
        trace.setInvestigation(investigation);
        trace.setStepType("TOOL_CALL");
        trace.setStepDescription("Executed findClass");
        trace.setObservation("found UserController");
        trace.setTimestamp(LocalDateTime.of(2026, 12, 29, 10, 0));

        AgentTraceResponse response = AgentTraceResponse.from(trace);

        assertEquals(3L, response.id());
        assertEquals(7L, response.investigationId());
        assertEquals("TOOL_CALL", response.stepType());
        assertEquals("Executed findClass", response.description());
        assertEquals("found UserController", response.observation());
    }

    @Test
    void from_NullInvestigation_ShouldCarryNullInvestigationId() {
        AgentTrace trace = new AgentTrace();
        trace.setId(3L);
        trace.setInvestigation(null);
        trace.setStepType("DECISION");
        trace.setStepDescription("classified");
        trace.setTimestamp(LocalDateTime.of(2026, 12, 29, 10, 0));

        assertNull(AgentTraceResponse.from(trace).investigationId());
    }
}
