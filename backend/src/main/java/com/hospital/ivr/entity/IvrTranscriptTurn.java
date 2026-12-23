package com.hospital.ivr.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "ivr_transcript_turns")
public class IvrTranscriptTurn {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private IvrCallSession session;

    @Column(name = "turn_index", nullable = false)
    private int turnIndex;

    @Column(nullable = false, length = 16)
    private String speaker;

    @Column(nullable = false, length = 16)
    private String language;

    @Column(length = 40)
    private String stage;

    @Column(length = 48)
    private String intent;

    @Column(name = "message_text", nullable = false, columnDefinition = "TEXT")
    private String messageText;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public IvrCallSession getSession() { return session; }
    public void setSession(IvrCallSession session) { this.session = session; }
    public int getTurnIndex() { return turnIndex; }
    public void setTurnIndex(int turnIndex) { this.turnIndex = turnIndex; }
    public String getSpeaker() { return speaker; }
    public void setSpeaker(String speaker) { this.speaker = speaker; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public String getStage() { return stage; }
    public void setStage(String stage) { this.stage = stage; }
    public String getIntent() { return intent; }
    public void setIntent(String intent) { this.intent = intent; }
    public String getMessageText() { return messageText; }
    public void setMessageText(String messageText) { this.messageText = messageText; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
