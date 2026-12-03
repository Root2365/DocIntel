package com.docintel.backend.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Repository;

import com.docintel.backend.entity.ChatMessage;

@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findBySession_IdOrderByCreatedAtAsc(Long sessionId);

    List<ChatMessage> findTop4BySession_IdOrderByCreatedAtDescIdDesc(
            Long sessionId
    );

    void deleteBySession_Id(Long sessionId);

    @Modifying
    @Transactional
    @Query("delete from ChatMessage message where message.session.user.id = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}