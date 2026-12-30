package edu.college.advisor.repository;

import edu.college.advisor.entity.AgentMemory;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentMemoryRepository extends JpaRepository<AgentMemory, String> {}
