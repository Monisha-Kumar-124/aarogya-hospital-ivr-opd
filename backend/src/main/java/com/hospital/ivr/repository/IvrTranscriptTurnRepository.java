package com.hospital.ivr.repository;

import com.hospital.ivr.entity.IvrTranscriptTurn;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface IvrTranscriptTurnRepository extends JpaRepository<IvrTranscriptTurn, Long> {
    List<IvrTranscriptTurn> findBySessionIdOrderByTurnIndexAsc(Long sessionId);
    int countBySessionId(Long sessionId);
}
