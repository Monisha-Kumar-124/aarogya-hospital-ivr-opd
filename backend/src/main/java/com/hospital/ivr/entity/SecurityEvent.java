package com.hospital.ivr.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "security_events")
public class SecurityEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_type", nullable = false, length = 48)
    private String eventType;

    @Column(nullable = false, length = 16)
    private String severity;

    @Column(name = "actor_username", length = 64)
    private String actorUsername;

    @Column(name = "actor_role", length = 32)
    private String actorRole;

    @Column(name = "source_component", nullable = false, length = 40)
    private String sourceComponent;

    @Column(nullable = false)
    private boolean blocked = true;

    @Column(nullable = false, length = 255)
    private String summary;

    @Column(columnDefinition = "TEXT")
    private String details;

    @Column(name = "caller_identifier", length = 64)
    private String callerIdentifier;

    @Column(name = "call_session_id", length = 64)
    private String callSessionId;

    @Column(name = "requested_query", length = 500)
    private String requestedQuery;

    @Column(name = "detected_intent", length = 64)
    private String detectedIntent;

    @Column(name = "detection_reason", length = 500)
    private String detectionReason;

    @Column(name = "action_taken", nullable = false, length = 32)
    private String actionTaken = "BLOCKED";

    @Column(name = "repeat_count", nullable = false)
    private int repeatCount = 1;

    @Column(name = "risk_score", nullable = false)
    private int riskScore = 25;

    @Column(name = "caller_flagged", nullable = false)
    private boolean callerFlagged = false;

    @Column(name = "review_status", nullable = false, length = 24)
    private String reviewStatus = "OPEN";

    @Column(name = "reviewed_by", length = 64)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "review_notes", length = 255)
    private String reviewNotes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }
    public String getActorUsername() { return actorUsername; }
    public void setActorUsername(String actorUsername) { this.actorUsername = actorUsername; }
    public String getActorRole() { return actorRole; }
    public void setActorRole(String actorRole) { this.actorRole = actorRole; }
    public String getSourceComponent() { return sourceComponent; }
    public void setSourceComponent(String sourceComponent) { this.sourceComponent = sourceComponent; }
    public boolean isBlocked() { return blocked; }
    public void setBlocked(boolean blocked) { this.blocked = blocked; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public String getCallerIdentifier() { return callerIdentifier; }
    public void setCallerIdentifier(String callerIdentifier) { this.callerIdentifier = callerIdentifier; }
    public String getCallSessionId() { return callSessionId; }
    public void setCallSessionId(String callSessionId) { this.callSessionId = callSessionId; }
    public String getRequestedQuery() { return requestedQuery; }
    public void setRequestedQuery(String requestedQuery) { this.requestedQuery = requestedQuery; }
    public String getDetectedIntent() { return detectedIntent; }
    public void setDetectedIntent(String detectedIntent) { this.detectedIntent = detectedIntent; }
    public String getDetectionReason() { return detectionReason; }
    public void setDetectionReason(String detectionReason) { this.detectionReason = detectionReason; }
    public String getActionTaken() { return actionTaken; }
    public void setActionTaken(String actionTaken) { this.actionTaken = actionTaken; }
    public int getRepeatCount() { return repeatCount; }
    public void setRepeatCount(int repeatCount) { this.repeatCount = repeatCount; }
    public int getRiskScore() { return riskScore; }
    public void setRiskScore(int riskScore) { this.riskScore = riskScore; }
    public boolean isCallerFlagged() { return callerFlagged; }
    public void setCallerFlagged(boolean callerFlagged) { this.callerFlagged = callerFlagged; }
    public String getReviewStatus() { return reviewStatus; }
    public void setReviewStatus(String reviewStatus) { this.reviewStatus = reviewStatus; }
    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(LocalDateTime reviewedAt) { this.reviewedAt = reviewedAt; }
    public String getReviewNotes() { return reviewNotes; }
    public void setReviewNotes(String reviewNotes) { this.reviewNotes = reviewNotes; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
