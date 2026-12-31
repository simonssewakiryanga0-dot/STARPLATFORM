package com.starplatform.modules.ai.controller;

import com.starplatform.common.response.ApiResponse;
import com.starplatform.modules.ai.dto.AiChatDtos.AiChatRequest;
import com.starplatform.modules.ai.dto.AiChatDtos.AiChatResponse;
import com.starplatform.modules.ai.service.GeminiAssistantService;
import com.starplatform.security.StarPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "STAR AI Assistant", description = "Authenticated server-side Gemini AI proxy tailored to each user role")
public class AiAssistantController {

    private final GeminiAssistantService assistantService;

    public AiAssistantController(GeminiAssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @PostMapping("/chat")
    @Operation(summary = "Send a question to STAR AI (Gemini proxy — API key stays strictly on the backend)")
    public ResponseEntity<ApiResponse<AiChatResponse>> chat(
            @AuthenticationPrincipal StarPrincipal principal,
            @Valid @RequestBody AiChatRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.ok("STAR AI response generated", assistantService.chat(principal, request)));
    }
}
