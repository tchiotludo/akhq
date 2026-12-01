package org.akhq.controllers;

import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.akhq.AbstractTest;
import org.akhq.KafkaTestCluster;
import org.akhq.models.AccessControl;
import org.akhq.models.ShareGroup;
import org.akhq.models.ShareGroupMember;
import org.akhq.models.TopicPartition;
import org.akhq.modules.KafkaModule;
import org.akhq.utils.ResultPagedList;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaShareConsumer;
import org.apache.kafka.common.GroupState;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import jakarta.inject.Inject;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareGroupControllerTest extends AbstractTest {
    public static final String BASE_URL = "/api/" + KafkaTestCluster.CLUSTER_ID + "/share-group";
    public static final String GROUP_URL = BASE_URL + "/" + KafkaTestCluster.SHARE_GROUP;

    @Inject
    private KafkaModule kafkaModule;

    @Test
    void listApi() {
        ResultPagedList<ShareGroup> result = this.retrievePagedList(HttpRequest.GET(BASE_URL), ShareGroup.class);

        assertEquals(KafkaTestCluster.SHARE_GROUP_COUNT, result.getResults().size());
        assertEquals(KafkaTestCluster.SHARE_GROUP, result.getResults().get(0).getId());
    }

    @Test
    void homeApi() {
        ShareGroup result = this.retrieve(HttpRequest.GET(GROUP_URL), ShareGroup.class);

        assertEquals(KafkaTestCluster.SHARE_GROUP, result.getId());
        assertEquals(GroupState.EMPTY, result.getState());
        assertEquals(List.of(KafkaTestCluster.TOPIC_RANDOM), result.getTopics());
    }

    @Test
    void offsetsApi() {
        List<TopicPartition.ShareGroupOffset> result = this.retrieveList(
            HttpRequest.GET(GROUP_URL + "/offsets"),
            TopicPartition.ShareGroupOffset.class
        );

        assertFalse(result.isEmpty());
        assertTrue(result.stream().allMatch(offset -> offset.getTopic().equals(KafkaTestCluster.TOPIC_RANDOM)));
        assertTrue(result.stream().anyMatch(offset -> offset.getLag().isPresent() && offset.getLag().get() > 0));
    }

    @Test
    void membersApi() {
        List<ShareGroupMember> result = this.retrieveList(HttpRequest.GET(GROUP_URL + "/members"), ShareGroupMember.class);

        assertEquals(0, result.size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void activeMembersApi() throws Exception {
        String name = UUID.randomUUID().toString();
        Admin admin = kafkaModule.getAdminClient(KafkaTestCluster.CLUSTER_ID);
        admin.incrementalAlterConfigs(Map.of(
            new ConfigResource(ConfigResource.Type.GROUP, name),
            List.of(new AlterConfigOp(new ConfigEntry("share.auto.offset.reset", "earliest"), AlterConfigOp.OpType.SET))
        )).all().get();

        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KafkaTestCluster.readClusterInfo().getKafka());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, name);

        try (KafkaShareConsumer<byte[], byte[]> consumer = new KafkaShareConsumer<>(properties, new ByteArrayDeserializer(), new ByteArrayDeserializer())) {
            consumer.subscribe(Collections.singletonList(KafkaTestCluster.TOPIC_RANDOM));

            // records only come back once the member has an assignment
            ConsumerRecords<byte[], byte[]> records = ConsumerRecords.empty();
            for (int attempt = 0; attempt < 30 && records.isEmpty(); attempt++) {
                records = consumer.poll(Duration.ofMillis(1000));
            }
            assertFalse(records.isEmpty());

            // read as maps: the model's assignments list has no setter
            List<Map> result = this.retrieveList(HttpRequest.GET(BASE_URL + "/" + name + "/members"), Map.class);
            assertEquals(1, result.size());

            List<Map<String, Object>> assignments = (List<Map<String, Object>>) result.get(0).get("assignments");
            assertFalse(assignments.isEmpty());
            assertTrue(assignments.stream().allMatch(assignment -> KafkaTestCluster.TOPIC_RANDOM.equals(assignment.get("topic"))));
        } finally {
            // close() waits for the leave; retry in case the group is not empty yet
            await().atMost(Duration.ofSeconds(30))
                .ignoreExceptions()
                .untilAsserted(() -> admin.deleteShareGroups(List.of(name)).all().get());
        }
    }

    @Test
    void aclsApi() {
        List<AccessControl> result = this.retrieveList(HttpRequest.GET(BASE_URL + "/groupConsumer/acls"), AccessControl.class);

        assertEquals(2, result.size());
        assertEquals("user:toto", result.get(0).getPrincipal());
        assertEquals("user:tata", result.get(1).getPrincipal());
    }

    @Test
    void unknownGroupApi() {
        HttpClientResponseException e = assertThrows(
            HttpClientResponseException.class,
            () -> this.retrieve(HttpRequest.GET(BASE_URL + "/unknown"), ShareGroup.class)
        );

        assertEquals(HttpStatus.CONFLICT, e.getStatus());
    }

    @Test
    void consumerGroupIsNotAShareGroupApi() {
        HttpClientResponseException e = assertThrows(
            HttpClientResponseException.class,
            () -> this.retrieve(HttpRequest.GET(BASE_URL + "/consumer-0"), ShareGroup.class)
        );

        assertEquals(HttpStatus.CONFLICT, e.getStatus());
    }
}
