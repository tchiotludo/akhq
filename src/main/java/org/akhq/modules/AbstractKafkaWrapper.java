package org.akhq.modules;


import com.google.common.collect.ImmutableMap;
import org.akhq.models.Partition;
import org.akhq.models.audit.ConsumerGroupAuditEvent;
import org.akhq.models.audit.ShareGroupAuditEvent;
import org.akhq.models.audit.TopicAuditEvent;
import org.akhq.utils.Logger;
import org.apache.kafka.clients.admin.*;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.consumer.OffsetAndTimestamp;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.acl.AclBinding;
import org.apache.kafka.common.acl.AclBindingFilter;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.ApiException;
import org.apache.kafka.common.errors.ClusterAuthorizationException;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.SecurityDisabledException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.apache.kafka.common.errors.UnsupportedVersionException;

import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.inject.Inject;

import static java.util.stream.Collectors.*;

abstract public class AbstractKafkaWrapper {
    @Inject
    private KafkaModule kafkaModule;

    @Inject
    private AzureEventHubOffsetClient azureEventHubOffsetClient;

    @Inject
    private AuditModule auditModule;

    private final Map<String, DescribeClusterResult> cluster = new HashMap<>();

    public QuorumInfo describeMetadataQuorum(String clusterId)
        throws ExecutionException, InterruptedException, java.util.concurrent.TimeoutException {
        // Do not cache: an election must be visible on the next Nodes refresh.
        int timeoutMs = 5000;
        return kafkaModule.getAdminClient(clusterId)
            .describeMetadataQuorum(new DescribeMetadataQuorumOptions().timeoutMs(timeoutMs))
            .quorumInfo().get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    public DescribeClusterResult describeCluster(String clusterId) throws ExecutionException {
        if (!this.cluster.containsKey(clusterId)) {
            DescribeClusterResult cluster = kafkaModule.getAdminClient(clusterId).describeCluster();

            Logger.call(cluster.clusterId(), "Get cluster");
            Logger.call(cluster.nodes() , "Get nodes");
            Logger.call(cluster.controller() , "Get contoller");

            return cluster;
        }
        return this.cluster.get(clusterId);
    }

    private Map<String, Collection<TopicListing>> listTopics = new HashMap<>();

    public Collection<TopicListing> listTopics(String clusterId) throws ExecutionException {
        if (!this.listTopics.containsKey(clusterId)) {
            this.listTopics.put(clusterId, Logger.call(
                kafkaModule.getAdminClient(clusterId).listTopics(
                    new ListTopicsOptions().listInternal(true)
                ).listings(),
                "List topics"
            ));
        }

        return this.listTopics.get(clusterId);
    }

    private final Map<String, Map<String, TopicDescription>> describeTopics = new HashMap<>();

    public Map<String, TopicDescription> describeTopics(String clusterId, List<String> topics) throws ExecutionException {
        describeTopics.computeIfAbsent(clusterId, s -> new HashMap<>());

        List<String> list = new ArrayList<>(topics);
        list.removeIf(value -> this.describeTopics.get(clusterId).containsKey(value));

        if (list.size() > 0) {
            Map<String, TopicDescription> description = Logger.call(
                kafkaModule.getAdminClient(clusterId)
                    .describeTopics(list)
                    .allTopicNames(),
                "Describe Topics {}",
                topics
            );

            this.describeTopics.get(clusterId).putAll(description);
        }

        return this.describeTopics
            .get(clusterId)
            .entrySet()
            .stream()
            .filter(e -> topics.contains(e.getKey()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public void createTopics(String clusterId, String name, int partitions, short replicationFactor,
        List<org.akhq.models.Config> configs) throws ExecutionException {
        Map<String, String> kafkaTopicConfigs = new HashMap<>();

        configs.forEach(c-> kafkaTopicConfigs.put(c.getName(), c.getValue()));

        NewTopic topic = new NewTopic(name, partitions, replicationFactor).configs(kafkaTopicConfigs);

        Logger.call(kafkaModule
            .getAdminClient(clusterId)
            .createTopics(Collections.singleton(topic))
            .all(),
            "Create Topics",
            Collections.singletonList(name)
        );

        auditModule.save(TopicAuditEvent.newTopic(clusterId, name, partitions, kafkaTopicConfigs));

        listTopics = new HashMap<>();
    }

    public void alterTopicPartition(String clusterId, String name, int partitions) throws ExecutionException {
        Map<String, NewPartitions> newPartitionMap = new HashMap<>();
        newPartitionMap.put(name, NewPartitions.increaseTo(partitions));

        Logger.call(kafkaModule
            .getAdminClient(clusterId)
            .createPartitions(newPartitionMap).all(),
            "Increase Topic partition",
            Collections.singletonList(name)
        );

        auditModule.save(TopicAuditEvent.increasePartitions(clusterId, name, partitions));
    }

    public void deleteTopics(String clusterId, String name) throws ExecutionException {
        Logger.call(kafkaModule.getAdminClient(clusterId)
            .deleteTopics(Collections.singleton(name))
            .all(),
            "Delete Topic",
            Collections.singletonList(name)
        );

        auditModule.save(TopicAuditEvent.deleteTopic(clusterId, name));

        listTopics = new HashMap<>();
    }

    private final Map<String, Map<String, List<Partition.Offsets>>> describeTopicsOffsets = new HashMap<>();

    public Map<String, List<Partition.Offsets>> describeTopicsOffsets(String clusterId, List<String> topics) throws ExecutionException, InterruptedException {
        describeTopicsOffsets.computeIfAbsent(clusterId, s -> new HashMap<>());

        List<String> list = new ArrayList<>(topics);
        list.removeIf(value -> this.describeTopicsOffsets.get(clusterId).containsKey(value));

        if (list.size() > 0) {
            Map<String, List<Partition.Offsets>> finalOffsets = Logger.call(
                () -> {
                    List<TopicPartition> collect = this.describeTopics(clusterId, topics).entrySet()
                        .stream()
                        .flatMap(topicDescription -> topicDescription
                            .getValue()
                            .partitions()
                            .stream()
                            .map(topicPartitionInfo ->
                                new TopicPartition(topicDescription.getValue().name(), topicPartitionInfo.partition())
                            )
                        )
                        .collect(Collectors.toList());

                    if (kafkaModule.isAzureEventHub(clusterId)) {
                        return azureEventHubOffsetClient.getOffsets(clusterId, collect);
                    }

                    Map<TopicPartition, Long> startOffsetsToSearch = collect.stream().map(p ->
                        new AbstractMap.SimpleEntry<>(p, 0L))
                        .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

                    KafkaConsumer<byte[], byte[]> consumer = kafkaModule.getConsumer(clusterId);
                    // KAFKA-7556: beginningOffsets always return 0. Use offsetsForTimes instead
                    Map<TopicPartition, OffsetAndTimestamp> begins = consumer.offsetsForTimes(startOffsetsToSearch);

                    Map<TopicPartition, Long> ends = consumer.endOffsets(collect);
                    consumer.close();

                    return begins.entrySet().stream()
                        .collect(groupingBy(
                            o -> o.getKey().topic(),
                            mapping(
                                begin ->
                                    new Partition.Offsets(
                                        begin.getKey().partition(),
                                        begin.getValue() != null ? begin.getValue().offset() : ends.get(begin.getKey()),
                                        ends.get(begin.getKey())
                                    ),
                                toList()
                            )
                        ));
                },
                "Describe Topics Offsets {}",
                topics
            );

            this.describeTopicsOffsets.get(clusterId).putAll(finalOffsets);
        }

        return this.describeTopicsOffsets.get(clusterId);
    }

    private final Map<String, Collection<ConsumerGroupListing>> listConsumerGroups = new HashMap<>();

    public Collection<ConsumerGroupListing> listConsumerGroups(String clusterId) throws ExecutionException {
        if (!this.listConsumerGroups.containsKey(clusterId)) {
            this.listConsumerGroups.put(clusterId, Logger.call(
                kafkaModule.getAdminClient(clusterId).listConsumerGroups().all(),
                "List ConsumerGroups",
                null
            ));
        }

        return this.listConsumerGroups.get(clusterId);
    }

    private Map<String, Map<String, ConsumerGroupDescription>> describeConsumerGroups = new HashMap<>();

    public Map<String, ConsumerGroupDescription> describeConsumerGroups(String clusterId, List<String> groups) {
        describeConsumerGroups.computeIfAbsent(clusterId, s -> new HashMap<>());

        List<String> list = new ArrayList<>(groups);
        list.removeIf(value -> this.describeConsumerGroups.get(clusterId).containsKey(value));

        if (!list.isEmpty()) {
            Map<String, ConsumerGroupDescription> description = null;
            try {
                description = Logger.call(
                    kafkaModule.getAdminClient(clusterId)
                        .describeConsumerGroups(groups)
                        .all(),
                    "Describe ConsumerGroups {}",
                    groups
                );
            } catch (ExecutionException e) {
                throw new RuntimeException(e);
            }

            this.describeConsumerGroups.get(clusterId).putAll(description);
        }

        return this.describeConsumerGroups
            .get(clusterId)
            .entrySet()
            .stream()
            .filter(e -> groups.contains(e.getKey()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public void deleteConsumerGroups(String clusterId, String name) throws ApiException, ExecutionException {
        Logger.call(kafkaModule
            .getAdminClient(clusterId)
            .deleteConsumerGroups(Collections.singleton(name))
            .all(),
            "deleteConsumerGroups",
            Collections.singletonList(name)
        );

        auditModule.save(ConsumerGroupAuditEvent.deleteGroup(clusterId, name));

        describeConsumerGroups = new HashMap<>();
        consumerGroupOffset = new HashMap<>();
    }

    private Map<String, Map<String, Map<TopicPartition, OffsetAndMetadata>>> consumerGroupOffset = new HashMap<>();

    public Map<TopicPartition, OffsetAndMetadata> consumerGroupsOffsets(String clusterId, String groupId) throws ExecutionException {
        consumerGroupOffset.computeIfAbsent(clusterId, s -> new HashMap<>());

        if (!this.consumerGroupOffset.get(clusterId).containsKey(groupId)) {
            this.consumerGroupOffset.get(clusterId).put(groupId, Logger.call(
                kafkaModule.getAdminClient(clusterId)
                    .listConsumerGroupOffsets(groupId)
                    .partitionsToOffsetAndMetadata(),
                "ConsumerGroup Offsets {}",
                Collections.singletonList(groupId)
            ));
        }

        return this.consumerGroupOffset.get(clusterId).get(groupId);
    }

    public void clearConsumerGroupsOffsets() {
        this.consumerGroupOffset = new HashMap<>();
    }

    private final Map<String, Collection<GroupListing>> listShareGroups = new HashMap<>();

    public Collection<GroupListing> listShareGroups(String clusterId) throws ExecutionException {
        if (!this.listShareGroups.containsKey(clusterId)) {
            Collection<GroupListing> groups;

            try {
                groups = Logger.call(
                    kafkaModule.getAdminClient(clusterId).listGroups(ListGroupsOptions.forShareGroups()).all(),
                    "List ShareGroups",
                    null
                );
            } catch (UnsupportedVersionException e) {
                // Brokers older than 3.8 cannot filter groups by type, and have no share groups
                groups = Collections.emptyList();
            }

            this.listShareGroups.put(clusterId, groups);
        }

        return this.listShareGroups.get(clusterId);
    }

    private final Map<String, Map<String, ShareGroupDescription>> describeShareGroups = new HashMap<>();

    public Map<String, ShareGroupDescription> describeShareGroups(String clusterId, List<String> groups) throws ExecutionException {
        Map<String, ShareGroupDescription> cache = describeShareGroups.computeIfAbsent(clusterId, s -> new HashMap<>());

        List<String> uncached = groups.stream()
            .filter(group -> !cache.containsKey(group))
            .distinct()
            .collect(Collectors.toList());

        if (!uncached.isEmpty()) {
            Map<String, KafkaFuture<ShareGroupDescription>> futures = kafkaModule.getAdminClient(clusterId)
                .describeShareGroups(uncached)
                .describedGroups();

            for (Map.Entry<String, KafkaFuture<ShareGroupDescription>> future : futures.entrySet()) {
                try {
                    cache.put(future.getKey(), Logger.call(
                        future.getValue(),
                        "Describe ShareGroup {}",
                        Collections.singletonList(future.getKey())
                    ));
                } catch (GroupIdNotFoundException e) {
                    // Unknown, deleted since it was listed, or not a share group
                }
            }
        }

        return cache.entrySet()
            .stream()
            .filter(e -> groups.contains(e.getKey()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private final Map<String, Map<String, Map<TopicPartition, SharePartitionOffsetInfo>>> shareGroupOffsets = new HashMap<>();

    /**
     * List the share-partition start offsets of share groups. A null value in a group's map means the partition
     * has no start offset yet. Unknown groups get an empty map.
     */
    public Map<String, Map<TopicPartition, SharePartitionOffsetInfo>> shareGroupsOffsets(String clusterId, List<String> groups) throws ExecutionException {
        Map<String, Map<TopicPartition, SharePartitionOffsetInfo>> cache = shareGroupOffsets.computeIfAbsent(clusterId, s -> new HashMap<>());

        Map<String, ListShareGroupOffsetsSpec> uncached = groups.stream()
            .filter(group -> !cache.containsKey(group))
            .distinct()
            .collect(Collectors.toMap(Function.identity(), group -> new ListShareGroupOffsetsSpec()));

        if (!uncached.isEmpty()) {
            ListShareGroupOffsetsResult result = kafkaModule.getAdminClient(clusterId).listShareGroupOffsets(uncached);

            for (String group : uncached.keySet()) {
                cache.put(group, Logger.call(
                    result.partitionsToOffsetInfo(group),
                    "ShareGroup Offsets {}",
                    Collections.singletonList(group)
                ));
            }
        }

        return cache.entrySet()
            .stream()
            .filter(e -> groups.contains(e.getKey()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public void alterShareGroupOffsets(String clusterId, String groupName, Map<TopicPartition, Long> offsets) throws ExecutionException {
        AlterShareGroupOffsetsResult result = kafkaModule.getAdminClient(clusterId).alterShareGroupOffsets(groupName, offsets);

        ApiException error = null;
        try {
            Logger.call(result.all(), "Alter ShareGroup Offsets {}", Collections.singletonList(groupName));
        } catch (ApiException e) {
            error = e;
        }

        // The update is not transactional: audit every topic with at least one partition updated
        offsets.keySet().stream()
            .filter(partition -> !result.partitionResult(partition).isCompletedExceptionally())
            .map(TopicPartition::topic)
            .distinct()
            .forEach(topic -> auditModule.save(ShareGroupAuditEvent.updateOffsets(clusterId, topic, groupName)));

        clearShareGroups();

        if (error != null) {
            throw error;
        }
    }

    public void deleteShareGroupOffsets(String clusterId, String groupName, String topicName) throws ExecutionException {
        Logger.call(
            kafkaModule.getAdminClient(clusterId).deleteShareGroupOffsets(groupName, Collections.singleton(topicName)).all(),
            "Delete ShareGroup Offsets {}",
            Arrays.asList(groupName, topicName)
        );

        auditModule.save(ShareGroupAuditEvent.deleteGroupOffsets(clusterId, groupName, topicName));
        clearShareGroups();
    }

    public void deleteShareGroup(String clusterId, String groupName) throws ExecutionException {
        Logger.call(
            kafkaModule.getAdminClient(clusterId).deleteShareGroups(Collections.singleton(groupName)).all(),
            "Delete ShareGroup {}",
            Collections.singletonList(groupName)
        );

        auditModule.save(ShareGroupAuditEvent.deleteGroup(clusterId, groupName));
        clearShareGroups();
    }

    private void clearShareGroups() {
        this.listShareGroups.clear();
        this.describeShareGroups.clear();
        this.shareGroupOffsets.clear();
    }

    private final Map<String, Map<Integer, Map<String, LogDirDescription>>> logDirs = new HashMap<>();

    public Map<Integer, Map<String, LogDirDescription>> describeLogDir(String clusterId) throws ExecutionException, InterruptedException {
        if (!this.logDirs.containsKey(clusterId)) {
            this.logDirs.put(clusterId, Logger.call(
                () -> {
                    try {
                        return kafkaModule.getAdminClient(clusterId)
                            .describeLogDirs(this.describeCluster(clusterId).nodes().get()
                                .stream()
                                .map(Node::id)
                                .collect(Collectors.toList())
                            )
                            .allDescriptions()
                            .get();
                    } catch (ExecutionException e) {
                        if (e.getCause() instanceof ClusterAuthorizationException || e.getCause() instanceof TopicAuthorizationException || e.getCause() instanceof UnsupportedVersionException ||
                            e.getCause() instanceof TimeoutException) {
                            return new HashMap<>();
                        }

                        if (e.getCause() instanceof ApiException) {
                            throw (ApiException) e.getCause();
                        }

                        throw e;
                    }
                },
                "List Log dir",
                null
            ));
        }

        return this.logDirs.get(clusterId);
    }

    private Map<String, Map<ConfigResource, Config>> describeConfigs = new HashMap<>();

    public Map<ConfigResource, Config> describeConfigs(String clusterId, ConfigResource.Type type, List<String> names) throws ExecutionException, InterruptedException {
        describeConfigs.computeIfAbsent(clusterId, s -> new HashMap<>());

        List<String> list = new ArrayList<>(names);
        list.removeIf(value -> this.describeConfigs.get(clusterId).entrySet()
            .stream()
            .filter(entry -> entry.getKey().type() == type)
            .anyMatch(entry -> entry.getKey().name().equals(value))
        );

        if (list.size() > 0) {
            Map<ConfigResource, Config> description = Logger.call(
                () -> {
                    try {
                        return kafkaModule.getAdminClient(clusterId)
                            .describeConfigs(names.stream()
                                .map(s -> new ConfigResource(type, s))
                                .collect(Collectors.toList())
                            )
                            .all()
                            .get();
                    } catch (ExecutionException e) {
                        if (e.getCause() instanceof SecurityDisabledException || e.getCause() instanceof ClusterAuthorizationException || e.getCause() instanceof TopicAuthorizationException) {
                            return ImmutableMap.of();
                        }

                        if (e.getCause() instanceof ApiException) {
                            throw (ApiException) e.getCause();
                        }

                        throw e;
                    }
                },
                "Describe Topic Config {}",
                names
            );

            this.describeConfigs.get(clusterId).putAll(description);
        }

        return this.describeConfigs
            .get(clusterId)
            .entrySet()
            .stream()
            .filter(e -> e.getKey().type() == type)
            .filter(e -> names.contains(e.getKey().name()))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public void alterConfigs(String clusterId, Map<ConfigResource, Collection<AlterConfigOp>> configs) throws ExecutionException {
        Logger.call(
            kafkaModule.getAdminClient(clusterId)
                .incrementalAlterConfigs(configs)
                .all(),
            "Alter configs",
            Collections.singletonList(clusterId)
        );

        configs.forEach(
            (k, v) -> {
                if (Objects.requireNonNull(k.type()) == ConfigResource.Type.TOPIC) {
                    // Include both SET and DELETE operations in audit logging
                    // For DELETE operations, use empty string as placeholder since value is null
                    Map<String, String> configChanges = v.stream()
                        .map(op -> {
                            ConfigEntry entry = op.configEntry();
                            String value = entry.value() != null ? entry.value() : "";
                            return new AbstractMap.SimpleEntry<>(entry.name(), value);
                        })
                        .collect(toMap(Map.Entry::getKey, Map.Entry::getValue));

                    if (!configChanges.isEmpty()) {
                        auditModule.save(TopicAuditEvent.configChange(clusterId, k.name(), configChanges));
                    }
                }
            }
        );

        this.describeConfigs = new HashMap<>();
    }

    private final Map<String, Map<AclBindingFilter, Collection<AclBinding>>> describeAcls = new HashMap<>();

    public Collection<AclBinding> describeAcls(String clusterId, AclBindingFilter filter) throws ExecutionException, InterruptedException {
        describeAcls.computeIfAbsent(clusterId, s -> new HashMap<>());

        if (!this.describeAcls.get(clusterId).containsKey(filter)) {
            this.describeAcls.get(clusterId).put(filter, Logger.call(
                () -> {
                    try {
                        return kafkaModule.getAdminClient(clusterId)
                            .describeAcls(filter)
                            .values()
                            .get();
                    } catch (ApiException e) {
                        if (e.getCause() instanceof SecurityDisabledException || e.getCause() instanceof ClusterAuthorizationException || e.getCause() instanceof TopicAuthorizationException) {
                            return Collections.emptyList();
                        }

                        if (e.getCause() instanceof ApiException) {
                            throw (ApiException) e.getCause();
                        }

                        throw e;
                    }
                },
                "Describe Acls config",
                null
            ));
        }

        return describeAcls.get(clusterId).get(filter);
    }

    public void deleteConsumerGroupOffsets(String clusterId, String groupName, String topicName)
        throws ExecutionException {
        final Map<String, TopicDescription> topics = describeTopics(clusterId, List.of(topicName));
        if (topics.containsKey(topicName)) {
            final TopicDescription topic = topics.get(topicName);
            final Set<TopicPartition> topicPartitions = topic.partitions().stream()
                .map(p -> new TopicPartition(topicName, p.partition()))
                .collect(toSet());

            Logger.call(kafkaModule
                    .getAdminClient(clusterId)
                    .deleteConsumerGroupOffsets(groupName, topicPartitions)
                    .all(),
                "Delete consumer group offsets from topic {}",
                List.of(groupName, topicName)
            );

            auditModule.save(ConsumerGroupAuditEvent.deleteGroupOffsets(clusterId, groupName, topicName));
        }
    }
}
