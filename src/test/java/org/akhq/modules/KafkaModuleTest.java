package org.akhq.modules;

import jakarta.inject.Inject;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.apache.kafka.clients.admin.AdminClient;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class KafkaModuleTest extends AbstractTest {
    @Inject
    private KafkaModule kafkaModule;

    @Test
    void adminClientIsRecreatedWhenItsThreadHasExited() throws Exception {
        AdminClient first = kafkaModule.getAdminClient(KafkaTestCluster.CLUSTER_ID);
        assertSame(first, kafkaModule.getAdminClient(KafkaTestCluster.CLUSTER_ID));

        first.close(Duration.ofSeconds(5));

        AdminClient second = kafkaModule.getAdminClient(KafkaTestCluster.CLUSTER_ID);
        assertNotSame(first, second);
        assertFalse(second.listTopics().names().get().isEmpty());
    }
}
