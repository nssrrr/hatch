package com.hatch.inbox.conversation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Workspace-scoped by @TenantId, like every repository here. Messages are ordered by Meta's time, then by when we stored
// them, because Meta's times are whole seconds.
interface MessageRepository extends JpaRepository<Message, UUID> {

    boolean existsByWamid(String wamid);

    // One query for the whole inbox list: each conversation's newest message, with its conversation and contact
    @Query("select m from Message m join fetch m.conversation c join fetch c.contact where m.id = (select newest.id from Message newest where newest.conversation = c order by newest.sentAt desc, newest.storedAt desc limit 1) order by c.lastMessageAt desc, m.storedAt desc")
    List<Message> findLastMessageOfEachConversation();

    boolean existsByIdAndConversationId(UUID id, UUID conversationId);

    // The id is the last tie-breaker, so pages never skip or repeat a message
    @Query("select m from Message m where m.conversation.id = :conversationId order by m.sentAt desc, m.storedAt desc, m.id desc")
    List<Message> findNewestOf(UUID conversationId, Limit limit);

    @Query("select m from Message m where m.conversation.id = :conversationId and exists (select b from Message b where b.id = :before and (m.sentAt < b.sentAt or (m.sentAt = b.sentAt and m.storedAt < b.storedAt) or (m.sentAt = b.sentAt and m.storedAt = b.storedAt and m.id < b.id))) order by m.sentAt desc, m.storedAt desc, m.id desc")
    List<Message> findOlderThan(UUID conversationId, UUID before, Limit limit);
}
