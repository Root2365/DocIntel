package com.docintel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.docintel.backend.dto.QuestionRequest;
import com.docintel.backend.entity.ChatMessage;
import com.docintel.backend.entity.ChatSession;
import com.docintel.backend.entity.PdfDocument;
import com.docintel.backend.entity.Role;
import com.docintel.backend.entity.User;
import com.docintel.backend.repository.ChatMessageRepository;
import com.docintel.backend.repository.ChatSessionRepository;
import com.docintel.backend.repository.PdfRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

class QuestionServiceTest {

    private PdfRepository pdfRepository;
    private ChatSessionRepository sessionRepository;
    private ChatMessageRepository messageRepository;
    private VectorStore vectorStore;
    private LlmService llmService;
    private QuestionService questionService;
    private User user;
    private ChatSession session;

    @BeforeEach
    void setUp() {
        pdfRepository = mock(PdfRepository.class);
        sessionRepository = mock(ChatSessionRepository.class);
        messageRepository = mock(ChatMessageRepository.class);
        vectorStore = mock(VectorStore.class);
        llmService = mock(LlmService.class);
        questionService = new QuestionService(
                pdfRepository, sessionRepository, messageRepository, vectorStore, llmService
        );
        user = User.builder().id(1L).email("user@example.com").role(Role.USER).build();
        session = ChatSession.builder().id(9L).user(user).title("Project details").build();
        when(sessionRepository.findById(9L)).thenReturn(Optional.of(session));
        when(pdfRepository.findByOwner_IdOrderByUploadedAtDesc(1L)).thenReturn(
                List.of(PdfDocument.builder().id(17L).build())
        );
        when(vectorStore.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());
        when(messageRepository.findTop4BySession_IdOrderByCreatedAtDescIdDesc(9L)).thenReturn(
                List.of(ChatMessage.builder().role("user").content("Tell me about project Apollo").build())
        );
    }

    @Test
    void rewritesFollowUpWithRecentHistoryBeforeVectorSearch() {
        when(llmService.rewriteSearchQuery(
                "user: Tell me about project Apollo",
                "What was its launch date?"
        )).thenReturn("Project Apollo launch date");

        questionService.askQuestion(
                new QuestionRequest("What was its launch date?", null, 9L),
                user
        );

        ArgumentCaptor<SearchRequest> searchCaptor =
                ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(searchCaptor.capture());
        assertEquals("Project Apollo launch date", searchCaptor.getValue().getQuery());
        verify(llmService).rewriteSearchQuery(
                "user: Tell me about project Apollo",
                "What was its launch date?"
        );
    }

    @Test
    void usesRawFollowUpQueryWhenRewriteFails() {
        when(llmService.rewriteSearchQuery(any(), any()))
                .thenThrow(new IllegalStateException("AI rewrite unavailable"));

        questionService.askQuestion(
                new QuestionRequest("What was its launch date?", null, 9L),
                user
        );

        ArgumentCaptor<SearchRequest> searchCaptor =
                ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(searchCaptor.capture());
        assertEquals("What was its launch date?", searchCaptor.getValue().getQuery());
    }
}
