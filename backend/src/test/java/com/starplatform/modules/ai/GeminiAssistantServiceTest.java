package com.starplatform.modules.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.starplatform.modules.ai.dto.AiChatDtos.AiChatRequest;
import com.starplatform.modules.ai.dto.AiChatDtos.AiChatResponse;
import com.starplatform.modules.ai.service.GeminiAssistantService;
import com.starplatform.security.StarPrincipal;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeminiAssistantServiceTest {

    @Test
    void returnsGracefulFallbackWhenApiKeyMissing() {
        GeminiAssistantService service = new GeminiAssistantService(
                new ObjectMapper(), "", "gemini-2.5-flash", "https://generativelanguage.googleapis.com/v1beta", 15
        );
        StarPrincipal teacher = new StarPrincipal(
                UUID.randomUUID(), "t@school.ug", "Jane", "Doe",
                UUID.randomUUID(), false, List.of("TEACHER"), List.of(), UUID.randomUUID()
        );

        AiChatResponse res = service.chat(teacher, new AiChatRequest("How do I take attendance?", List.of()));
        assertTrue(res.fallback());
        assertTrue(res.reply().contains("GEMINI_API_KEY"));
    }

    @Test
    void enforcesPerUserRateLimitPerMinute() {
        GeminiAssistantService service = new GeminiAssistantService(
                new ObjectMapper(), "", "gemini-2.5-flash", "https://generativelanguage.googleapis.com/v1beta", 2
        );
        StarPrincipal student = new StarPrincipal(
                UUID.randomUUID(), "s@school.ug", "Alex", "Kato",
                UUID.randomUUID(), false, List.of("STUDENT"), List.of(), UUID.randomUUID()
        );

        AiChatResponse first = service.chat(student, new AiChatRequest("Question 1", List.of()));
        AiChatResponse second = service.chat(student, new AiChatRequest("Question 2", List.of()));
        AiChatResponse third = service.chat(student, new AiChatRequest("Question 3", List.of()));

        assertTrue(first.reply().contains("GEMINI_API_KEY"));
        assertTrue(second.reply().contains("GEMINI_API_KEY"));
        assertTrue(third.fallback());
        assertTrue(third.reply().toLowerCase().contains("limit"));
    }

    @Test
    void systemPromptIncludesUserRoleAndIsolationRule() {
        GeminiAssistantService service = new GeminiAssistantService(
                new ObjectMapper(), "", "gemini-2.5-flash", "https://generativelanguage.googleapis.com/v1beta", 15
        );
        StarPrincipal parent = new StarPrincipal(
                UUID.randomUUID(), "p@school.ug", "Grace", "Namono",
                UUID.randomUUID(), false, List.of("PARENT"), List.of(), UUID.randomUUID()
        );

        String prompt = service.buildSystemPrompt(parent);
        assertTrue(prompt.contains("PARENT"));
        assertTrue(prompt.contains("STAR PLATFORM"));
        assertTrue(prompt.toLowerCase().contains("tenant isolation"));
        assertFalse(prompt.contains("API_KEY"));
    }
}
