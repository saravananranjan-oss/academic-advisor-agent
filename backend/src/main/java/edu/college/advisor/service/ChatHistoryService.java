package edu.college.advisor.service;

import edu.college.advisor.entity.ChatMessage;
import edu.college.advisor.repository.ChatMessageRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Agent memory: the chat_message table. */
@Service
public class ChatHistoryService {

    private final ChatMessageRepository messages;

    public ChatHistoryService(ChatMessageRepository messages) {
        this.messages = messages;
    }

    /** The last {@code n} messages, oldest first. */
    @Transactional(readOnly = true)
    public List<ChatMessage> recent(String studentId, int n) {
        if (n <= 0) return List.of();
        List<ChatMessage> latest = new ArrayList<>(messages.findByStudentIdOrderByCreatedAtDescIdDesc(studentId, PageRequest.of(0, n)));
        Collections.reverse(latest);
        return latest;
    }

    @Transactional(readOnly = true)
    public List<ChatMessage> all(String studentId) {
        return messages.findByStudentIdOrderByCreatedAtAscIdAsc(studentId);
    }

    @Transactional
    public void saveExchange(String studentId, String question, String answer) {
        ChatMessage q = new ChatMessage(studentId, "user", question);
        messages.save(q);
        // One millisecond later, so the answer always sorts after its question
        messages.save(new ChatMessage(studentId, "assistant", answer, q.getCreatedAt().plusMillis(1)));
    }

    @Transactional
    public long clear(String studentId) {
        return messages.deleteByStudentId(studentId);
    }
}
