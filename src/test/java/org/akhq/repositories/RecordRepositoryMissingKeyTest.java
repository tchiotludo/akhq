package org.akhq.repositories;

import org.akhq.models.Config;
import org.akhq.modules.KafkaModule;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.config.TopicConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecordRepositoryMissingKeyTest {
    @Mock
    private KafkaModule kafkaModule;

    @Mock
    private ConfigRepository configRepository;

    @Mock
    private KafkaProducer<byte[], byte[]> producer;

    @Captor
    private ArgumentCaptor<ProducerRecord<byte[], byte[]>> produced;

    @InjectMocks
    private RecordRepository repository;

    @Test
    void produceWithoutKey() throws Exception {
        when(configRepository.findByTopic("test", "topic")).thenReturn(cleanupPolicy(TopicConfig.CLEANUP_POLICY_DELETE));
        when(kafkaModule.getProducer("test")).thenReturn(producer);
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));

        produce("value");

        verify(producer).send(produced.capture());
        assertNull(produced.getValue().key());
        assertArrayEquals("value".getBytes(), produced.getValue().value());
    }

    @Test
    void produceWithoutKeyOnCompactedTopic() throws Exception {
        when(configRepository.findByTopic("test", "topic")).thenReturn(cleanupPolicy(TopicConfig.CLEANUP_POLICY_COMPACT));

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, () -> produce("value"));

        assertEquals("Key missing for produce onto compacted topic", exception.getMessage());
    }

    private RecordMetadata produce(String value) throws Exception {
        return repository.produce("test", "topic", Optional.of(value), List.of(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty());
    }

    private static List<Config> cleanupPolicy(String policy) {
        return List.of(new Config(TopicConfig.CLEANUP_POLICY_CONFIG, policy));
    }
}
