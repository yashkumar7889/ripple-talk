package com.rippletalk.repository;

import com.rippletalk.model.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MessageRepository extends JpaRepository<Message, String> {

    /** Paginated conversation history (newest first), excludes soft-deleted rows */
    Page<Message> findByConversationIdAndDeletedFalseOrderByCreatedAtDesc(
            String conversationId, Pageable pageable);

    /** Count unread messages in a conversation sent by other users */
    @Query("""
        SELECT COUNT(m) FROM Message m
        WHERE m.conversationId = :convId
          AND m.status <> 'READ'
          AND m.sender.id <> :userId
          AND m.deleted = false
    """)
    long countUnread(@Param("convId") String conversationId,
                     @Param("userId") String userId);
}
