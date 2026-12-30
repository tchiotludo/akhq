package org.akhq.repositories;

import org.akhq.modules.AuditModule;
import org.akhq.modules.KafkaModule;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecordRepositoryProduceTest {
    @Mock
    private KafkaModule kafkaModule;

    @Mock
    private AuditModule auditModule;

    @Mock
    private KafkaProducer<byte[], byte[]> producer;

    @Captor
    private ArgumentCaptor<ProducerRecord<byte[], byte[]>> produced;

    @InjectMocks
    private RecordRepository repository;

    @BeforeEach
    void before() {
        when(kafkaModule.getProducer("test")).thenReturn(producer);
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {":", "=>", "|", "||", ".", "*"})
    void multiMessageSeparatorIsLiteral(String separator) throws Exception {
        String messages = "key1" + separator + "{\"id\":1}\n"
            + "key2" + separator + "a" + separator + "b";

        repository.produce("test", "topic", Optional.of(messages), List.of(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), true, Optional.of(separator));

        verify(producer, times(2)).send(produced.capture());
        assertEquals(
            List.of("key1 -> {\"id\":1}", "key2 -> a" + separator + "b"),
            produced.getAllValues().stream().map(r -> new String(r.key()) + " -> " + new String(r.value())).toList()
        );
    }

    @Test
    void multiMessageSeparatorCanBeATab() throws Exception {
        repository.produce("test", "topic", Optional.of("key1\t{\"id\":1}"), List.of(), Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), true, Optional.of("\\t"));

        verify(producer).send(produced.capture());
        assertEquals("key1", new String(produced.getValue().key()));
        assertEquals("{\"id\":1}", new String(produced.getValue().value()));
    }
}
