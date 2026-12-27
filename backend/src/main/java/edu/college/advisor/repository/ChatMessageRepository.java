package edu.college.advisor.repository;

import edu.college.advisor.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    // Sorted by time first: on TiDB Cloud, AUTO_INCREMENT ids are unique but not always in order
    List<ChatMessage> findByStudentIdOrderByCreatedAtDescIdDesc(String studentId, Pageable page);
    List<ChatMessage> findByStudentIdOrderByCreatedAtAscIdAsc(String studentId);
    long deleteByStudentId(String studentId);
}
