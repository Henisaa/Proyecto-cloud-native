package com.rutaexpress.kafkaadmin;

import java.util.List;

public record ErrorHandlingStateDto(
    String mainTopic,
    String dltTopic,
    String consumerGroup,
    long totalReceived,
    long totalProcessed,
    long totalDuplicatesIgnored,
    long totalRetries,
    long totalSentToDlt,
    long totalReprocessed,
    List<ProcessedMessageRegistro> processedMessages,
    List<DeadLetterMensajeDto> dltMessages,
    List<LogContextualDto> contextualLogs
) {
}
