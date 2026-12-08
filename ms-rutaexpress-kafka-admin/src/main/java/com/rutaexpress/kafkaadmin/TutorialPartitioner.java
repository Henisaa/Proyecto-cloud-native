package com.rutaexpress.kafkaadmin;

import org.apache.kafka.clients.producer.Partitioner;
import org.apache.kafka.common.Cluster;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.utils.Utils;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Particionador para el tutorial de Kafka:
 * - Sin Key: Distribuye en Round Robin entre las particiones disponibles (0, 1, 2...).
 * - Con Key: Sticky Partitioning mediante hash de la clave; todos los mensajes con la misma clave
 *   van a la misma partición, garantizando el orden de procesamiento.
 */
public class TutorialPartitioner implements Partitioner {

    private static final ConcurrentHashMap<String, AtomicInteger> TOPIC_COUNTERS = new ConcurrentHashMap<>();

    @Override
    public int partition(
        String topic,
        Object key,
        byte[] keyBytes,
        Object value,
        byte[] valueBytes,
        Cluster cluster
    ) {
        List<PartitionInfo> partitions = cluster.partitionsForTopic(topic);
        if (partitions == null) {
            return 0;
        }
        int numPartitions = partitions.size();
        if (numPartitions <= 0) {
            return 0;
        }

        // Con Key: Kafka usa el hash de la key -> todos a la misma partición
        if (keyBytes != null && keyBytes.length > 0) {
            return Utils.toPositive(Utils.murmur2(keyBytes)) % numPartitions;
        }

        // Sin Key: Round Robin entre particiones 0, 1, 2...
        AtomicInteger counter = TOPIC_COUNTERS.computeIfAbsent(topic, k -> new AtomicInteger(0));
        int next = counter.getAndIncrement();
        return Utils.toPositive(next) % numPartitions;
    }

    @Override
    public void close() {
    }

    @Override
    public void configure(Map<String, ?> configs) {
    }
}
