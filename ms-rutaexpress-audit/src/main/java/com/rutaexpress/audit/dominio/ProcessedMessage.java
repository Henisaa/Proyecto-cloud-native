package com.rutaexpress.audit.dominio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "PROCESSED_MESSAGES")
public class ProcessedMessage {

    @Id
    @Column(name = "message_id", nullable = false, length = 100)
    private String messageId;

    @Column(name = "topic", length = 150)
    private String topic;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt = Instant.now();

    public ProcessedMessage() {
    }

    public ProcessedMessage(String messageId, String topic) {
        this(messageId, topic, Instant.now());
    }

    public ProcessedMessage(String messageId, String topic, Instant processedAt) {
        this.messageId = messageId;
        this.topic = topic;
        this.processedAt = processedAt != null ? processedAt : Instant.now();
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }

    public void setProcessedAt(Instant processedAt) {
        this.processedAt = processedAt;
    }
}
