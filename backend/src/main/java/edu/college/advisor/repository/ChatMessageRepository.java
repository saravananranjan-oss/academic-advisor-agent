package edu.college.advisor.repository;

import edu.college.advisor.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    List<ChatMessage> findByStudentIdOrderByIdDesc(String studentId, Pageable page);
    List<ChatMessage> findByStudentIdOrderByIdAsc(String studentId);
    long deleteByStudentId(String studentId);
}
