package com.docintel.backend.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.docintel.backend.entity.ChatSession;

@Repository
public interface ChatSessionRepository extends JpaRepository<ChatSession, Long> {

    List<ChatSession> findByUser_IdOrderByCreatedAtDesc(Long userId);

    @Modifying
    @Transactional
    @Query("delete from ChatSession session where session.user.id = :userId")
    int deleteByUserId(@Param("userId") Long userId);
}