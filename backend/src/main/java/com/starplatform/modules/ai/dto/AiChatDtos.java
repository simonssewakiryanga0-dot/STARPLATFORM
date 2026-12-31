package com.starplatform.modules.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class AiChatDtos {

    private AiChatDtos() {
    }

    public record ChatMessage(
            @NotBlank @Size(max = 20) String role,
            @NotBlank @Size(max = 4000) String content
    ) {
    }

    public record AiChatRequest(
            @NotBlank(message = "Message is required")
            @Size(max = 2000, message = "Message cannot exceed 2000 characters")
            String message,
            @Size(max = 20, message = "Conversation history cannot exceed 20 messages")
            List<ChatMessage> history
    ) {
    }

    public record AiChatResponse(
            String reply,
            String model,
            boolean fallback,
            Instant timestamp
    ) {
    }
}
